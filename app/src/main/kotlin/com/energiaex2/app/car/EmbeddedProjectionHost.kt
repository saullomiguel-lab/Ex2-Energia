package com.energiaex2.app.car

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import com.energiaex2.app.BuildConfig

enum class ActiveProjection { NONE, CARPLAY, ANDROID_AUTO }

/**
 * Hospeda a superfície de vídeo hardware (60 FPS) do Apple CarPlay e do Android Auto
 * diretamente dentro de um TextureView no Dash (via serviços de sistema IExFeatureManager
 * e ISessionManager da central Flyme Auto), preservando a proporção nativa 1920×896 (15:7)
 * com encaminhamento de toque 1:1 e lifecycle serializado sem telas pretas.
 */
object EmbeddedProjectionHost {
    private const val TAG = "EmbeddedProjHost"

    const val NATIVE_WIDTH = 1920
    const val NATIVE_HEIGHT = 896
    const val NATIVE_ASPECT = NATIVE_WIDTH.toFloat() / NATIVE_HEIGHT.toFloat()

    private const val PKG_CARPLAY = "com.njda.carplay"
    private const val PKG_ANDROID_AUTO = "com.njda.aauto"

    private const val ACTION_CP_EXFEATURE = "carplay.exfeature.service"
    private const val ACTION_CP_SESSION = "carplay.session.service"
    private const val IFACE_CP_EXFEATURE = "com.njda.carplay.exfeature.IExFeatureManager"
    private const val IFACE_CP_SESSION = "com.njda.carplay.session.ISessionManager"
    private const val TX_CP_START = 16
    private const val TX_CP_STOP = 17
    private const val TX_CP_TOUCH = 14

    private const val ACTION_AA_EXFEATURE = "aauto.exfeature.service"
    private const val ACTION_AA_SESSION = "aauto.session.service"
    private const val IFACE_AA_EXFEATURE = "com.njda.aauto.exfeature.IExFeatureManager"
    private const val IFACE_AA_SESSION = "com.njda.aauto.session.ISessionManager"
    private const val TX_AA_START = 3
    private const val TX_AA_STOP = 4
    private const val TX_AA_TOUCH = 21

    private const val BROADCAST_CP = "com.njda.carplay.broadcast"
    private const val BROADCAST_AA = "com.njda.aauto.broadcast"

    private val hostThread by lazy { HandlerThread("ProjectionHost").apply { start() } }
    private val hostHandler by lazy { Handler(hostThread.looper) }

    private val touchThread by lazy { HandlerThread("ProjectionTouch").apply { start() } }
    private val touchHandler by lazy { Handler(touchThread.looper) }

    @Volatile private var cpExBinder: IBinder? = null
    @Volatile private var cpSessionBinder: IBinder? = null
    @Volatile private var aaExBinder: IBinder? = null
    @Volatile private var aaSessionBinder: IBinder? = null

    @Volatile private var attachedKind: ActiveProjection = ActiveProjection.NONE
    @Volatile private var attachedSurface: Surface? = null
    @Volatile private var currentSurface: Surface? = null
    @Volatile private var currentSurfaceTexture: SurfaceTexture? = null
    @Volatile private var desiredKind: ActiveProjection = ActiveProjection.NONE
    @Volatile private var isActivityResumed: Boolean = true
    @Volatile private var frameReceived: Boolean = false
    @Volatile private var lastTouchDownTime: Long = 0L
    @Volatile private var receiverRegistered: Boolean = false
    @Volatile private var reattachRunnable: Runnable? = null

    private val backgroundRecoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val notif = intent?.getStringExtra("notification") ?: return
            if (notif != "background") return
            val action = intent.action
            hostHandler.postDelayed({
                if (!isActivityResumed) return@postDelayed
                val kind = desiredKind
                val surf = currentSurface
                if (surf == null || !surf.isValid) return@postDelayed
                val matches = (action == BROADCAST_CP && kind == ActiveProjection.CARPLAY) ||
                    (action == BROADCAST_AA && kind == ActiveProjection.ANDROID_AUTO)
                if (matches) {
                    // Recupera automaticamente caso a Activity nativa em segundo plano tenha sido destruída pelo sistema
                    Log.i(TAG, "Recuperando projeção embutida após evento background ($kind)")
                    attachedKind = ActiveProjection.NONE
                    attachedSurface = null
                    performAttachLocked(force = true)
                }
            }, 180L)
        }
    }

    private val cpExConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            cpExBinder = service
            hostHandler.post { performAttachLocked(force = false) }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            cpExBinder = null
            hostHandler.post {
                if (attachedKind == ActiveProjection.CARPLAY) {
                    attachedKind = ActiveProjection.NONE
                    attachedSurface = null
                }
            }
        }
    }

    private val cpSessionConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            cpSessionBinder = service
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            cpSessionBinder = null
        }
    }

    private val aaExConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            aaExBinder = service
            hostHandler.post { performAttachLocked(force = false) }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            aaExBinder = null
            hostHandler.post {
                if (attachedKind == ActiveProjection.ANDROID_AUTO) {
                    attachedKind = ActiveProjection.NONE
                    attachedSurface = null
                }
            }
        }
    }

    private val aaSessionConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            aaSessionBinder = service
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            aaSessionBinder = null
        }
    }

    fun ensureBound(context: Context) {
        if (BuildConfig.DEMO) return
        val app = context.applicationContext
        if (!receiverRegistered) {
            receiverRegistered = true
            runCatching {
                val f = IntentFilter().apply {
                    addAction(BROADCAST_CP)
                    addAction(BROADCAST_AA)
                }
                app.registerReceiver(backgroundRecoveryReceiver, f)
            }
        }
        if (cpExBinder?.isBinderAlive != true) {
            runCatching {
                app.bindService(
                    Intent(ACTION_CP_EXFEATURE).setPackage(PKG_CARPLAY),
                    cpExConn,
                    Context.BIND_AUTO_CREATE,
                )
            }
        }
        if (cpSessionBinder?.isBinderAlive != true) {
            runCatching {
                app.bindService(
                    Intent(ACTION_CP_SESSION).setPackage(PKG_CARPLAY),
                    cpSessionConn,
                    Context.BIND_AUTO_CREATE,
                )
            }
        }
        if (aaExBinder?.isBinderAlive != true) {
            runCatching {
                app.bindService(
                    Intent(ACTION_AA_EXFEATURE).setPackage(PKG_ANDROID_AUTO),
                    aaExConn,
                    Context.BIND_AUTO_CREATE,
                )
            }
        }
        if (aaSessionBinder?.isBinderAlive != true) {
            runCatching {
                app.bindService(
                    Intent(ACTION_AA_SESSION).setPackage(PKG_ANDROID_AUTO),
                    aaSessionConn,
                    Context.BIND_AUTO_CREATE,
                )
            }
        }
    }

    /**
     * Cria um TextureView dimensionado para receber o buffer nativo 1920×896 (15:7)
     * com escalonamento por GPU, cantos arredondados perfeitos e toque 1:1.
     */
    fun createProjectionView(
        context: Context,
        getKind: () -> ActiveProjection,
    ): TextureView {
        ensureBound(context)
        return object : TextureView(context) {
            override fun onWindowVisibilityChanged(visibility: Int) {
                super.onWindowVisibilityChanged(visibility)
                if (visibility == VISIBLE) {
                    surfaceTexture?.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT)
                }
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                surfaceTexture?.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val kind = getKind()
                if (kind == ActiveProjection.NONE || width <= 0 || height <= 0) return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        parent?.requestDisallowInterceptTouchEvent(false)
                }
                forwardTouch(kind, event, width, height)
                return true
            }
        }.apply {
            isOpaque = true
            var ownSurface: Surface? = null
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    st.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT)
                    val newSurf = Surface(st)
                    val prevOwn = ownSurface
                    ownSurface = newSurf
                    val kind = getKind()
                    hostHandler.post {
                        currentSurfaceTexture = st
                        currentSurface = newSurf
                        desiredKind = kind
                        performAttachLocked(force = true)
                        if (prevOwn != null && prevOwn !== newSurf) {
                            runCatching { prevOwn.release() }
                        }
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                    st.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT)
                    val s = ownSurface ?: return
                    val kind = getKind()
                    hostHandler.post {
                        if (currentSurface === s && attachedKind == ActiveProjection.NONE && isActivityResumed) {
                            desiredKind = kind
                            performAttachLocked(force = false)
                        }
                    }
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    val dying = ownSurface
                    ownSurface = null
                    hostHandler.post {
                        // Só desanexa se esta TextureView ainda for a dona ativa da superfície!
                        if (dying != null && currentSurface === dying) {
                            currentSurface = null
                            if (currentSurfaceTexture === st) currentSurfaceTexture = null
                            performDetachLocked()
                        }
                        dying?.let { runCatching { it.release() } }
                    }
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                    frameReceived = true
                }
            }
        }
    }

    fun onHostResume(context: Context, kind: ActiveProjection) {
        isActivityResumed = true
        desiredKind = kind
        if (kind == ActiveProjection.NONE) {
            hostHandler.post { performDetachLocked() }
        } else {
            ensureBound(context)
            // Aguarda 140 ms para o TextureView finalizar onWindowVisibilityChanged(VISIBLE)
            // e reaplica o buffer nativo 1920×896 antes de reanexar o EGL do CarPlay/Android Auto.
            hostHandler.postDelayed({
                if (isActivityResumed && desiredKind == kind) {
                    runCatching { currentSurfaceTexture?.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT) }
                    performAttachLocked(force = true)
                }
            }, 140L)
        }
    }

    fun onHostPause() {
        isActivityResumed = false
        hostHandler.post { performDetachLocked() }
    }

    fun updateDesired(context: Context, kind: ActiveProjection) {
        desiredKind = kind
        if (kind == ActiveProjection.NONE) {
            hostHandler.post { performDetachLocked() }
        } else {
            ensureBound(context)
            hostHandler.post {
                if (isActivityResumed) performAttachLocked(force = attachedKind != kind)
            }
        }
    }

    /** Desanexa antes de abrir o CarPlay/Android Auto em tela cheia e executa o callback após concluir. */
    fun detachAndThen(onDetached: () -> Unit) {
        isActivityResumed = false
        hostHandler.post {
            performDetachLocked()
            onDetached()
        }
    }

    private fun cancelRetryLocked() {
        reattachRunnable?.let { hostHandler.removeCallbacks(it) }
        reattachRunnable = null
    }

    private fun performDetachLocked() {
        cancelRetryLocked()
        frameReceived = false
        val prev = attachedKind
        attachedKind = ActiveProjection.NONE
        attachedSurface = null
        if (BuildConfig.DEMO || prev == ActiveProjection.NONE) return
        if (prev == ActiveProjection.CARPLAY) {
            transactStop(cpExBinder, IFACE_CP_EXFEATURE, TX_CP_STOP)
        } else if (prev == ActiveProjection.ANDROID_AUTO) {
            transactStop(aaExBinder, IFACE_AA_EXFEATURE, TX_AA_STOP)
        }
    }

    private fun performAttachLocked(force: Boolean) {
        if (BuildConfig.DEMO || !isActivityResumed) return
        val surf = currentSurface ?: return
        if (!surf.isValid) return
        val kind = desiredKind
        if (kind == ActiveProjection.NONE) {
            performDetachLocked()
            return
        }
        val binder = if (kind == ActiveProjection.CARPLAY) cpExBinder else aaExBinder
        if (binder == null || !binder.isBinderAlive) return

        // Já anexado exatamente nesta superfície e recebendo frames: não mexe para evitar flicker ou popup!
        if (!force && attachedKind == kind && attachedSurface === surf && frameReceived) return

        cancelRetryLocked()
        val prev = attachedKind
        // Só envia STOP se estiver trocando entre CarPlay <-> Android Auto (evita disparar Activity tela cheia!)
        if (prev != ActiveProjection.NONE && prev != kind) {
            if (prev == ActiveProjection.CARPLAY) transactStop(cpExBinder, IFACE_CP_EXFEATURE, TX_CP_STOP)
            else transactStop(aaExBinder, IFACE_AA_EXFEATURE, TX_AA_STOP)
        }

        // Garante sempre o buffer nativo 1920×896 antes de o decoder EGL anexar à Surface (evita zoom ao voltar da tela cheia!)
        runCatching { currentSurfaceTexture?.setDefaultBufferSize(NATIVE_WIDTH, NATIVE_HEIGHT) }

        attachedKind = kind
        attachedSurface = surf
        frameReceived = false

        val ok = if (kind == ActiveProjection.CARPLAY) {
            transactStart(binder, IFACE_CP_EXFEATURE, TX_CP_START, surf, NATIVE_WIDTH, NATIVE_HEIGHT)
        } else {
            transactStart(binder, IFACE_AA_EXFEATURE, TX_AA_START, surf, NATIVE_WIDTH, NATIVE_HEIGHT)
        }
        if (!ok) {
            attachedKind = ActiveProjection.NONE
            attachedSurface = null
            return
        }

        // Autorecuperação leve caso o primeiro frame ainda não tenha chegado após voltar da tela cheia
        val retry = Runnable {
            if (!isActivityResumed || frameReceived || desiredKind != kind || currentSurface !== surf || !surf.isValid) {
                return@Runnable
            }
            val liveBinder = if (kind == ActiveProjection.CARPLAY) cpExBinder else aaExBinder
            if (liveBinder != null && liveBinder.isBinderAlive) {
                if (kind == ActiveProjection.CARPLAY) {
                    transactStart(liveBinder, IFACE_CP_EXFEATURE, TX_CP_START, surf, NATIVE_WIDTH, NATIVE_HEIGHT)
                } else {
                    transactStart(liveBinder, IFACE_AA_EXFEATURE, TX_AA_START, surf, NATIVE_WIDTH, NATIVE_HEIGHT)
                }
            }
        }
        reattachRunnable = retry
        hostHandler.postDelayed(retry, 650L)
    }

    private fun transactStart(
        binder: IBinder,
        iface: String,
        txCode: Int,
        surface: Surface,
        width: Int,
        height: Int,
    ): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(iface)
            data.writeInt(1)
            surface.writeToParcel(data, 0)
            data.writeInt(width)
            data.writeInt(height)
            binder.transact(txCode, data, reply, 0)
            reply.readException()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "transactStart($iface) falhou: ${t.message}")
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun transactStop(binder: IBinder?, iface: String, txCode: Int) {
        if (binder == null || !binder.isBinderAlive) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(iface)
            binder.transact(txCode, data, reply, 0)
            reply.readException()
        } catch (t: Throwable) {
            Log.w(TAG, "transactStop($iface) falhou: ${t.message}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun forwardTouch(kind: ActiveProjection, ev: MotionEvent, viewW: Int, viewH: Int) {
        if (BuildConfig.DEMO) return
        val binder = if (kind == ActiveProjection.CARPLAY) cpSessionBinder else aaSessionBinder
        if (binder == null || !binder.isBinderAlive) return
        val iface = if (kind == ActiveProjection.CARPLAY) IFACE_CP_SESSION else IFACE_AA_SESSION
        val tx = if (kind == ActiveProjection.CARPLAY) TX_CP_TOUCH else TX_AA_TOUCH

        val count = ev.pointerCount
        if (count <= 0) return
        val now = SystemClock.uptimeMillis()
        val masked = ev.actionMasked
        if (masked == MotionEvent.ACTION_DOWN || lastTouchDownTime == 0L) {
            lastTouchDownTime = now
        }
        val downTime = lastTouchDownTime
        if (masked == MotionEvent.ACTION_UP || masked == MotionEvent.ACTION_CANCEL) {
            lastTouchDownTime = 0L
        }

        val sx = NATIVE_WIDTH.toFloat() / viewW.toFloat()
        val sy = NATIVE_HEIGHT.toFloat() / viewH.toFloat()
        val props = Array(count) { i ->
            MotionEvent.PointerProperties().apply {
                id = ev.getPointerId(i)
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(count) { i ->
            MotionEvent.PointerCoords().apply {
                x = (ev.getX(i) * sx).coerceIn(0f, NATIVE_WIDTH.toFloat())
                y = (ev.getY(i) * sy).coerceIn(0f, NATIVE_HEIGHT.toFloat())
                pressure = 1f
                size = 1f
            }
        }
        val scaled = MotionEvent.obtain(
            downTime,
            now,
            ev.action,
            count,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0,
        )

        touchHandler.post {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(iface)
                data.writeInt(1)
                scaled.writeToParcel(data, 0)
                binder.transact(tx, data, reply, 0)
                reply.readException()
            } catch (t: Throwable) {
                Log.w(TAG, "forwardTouch($kind) falhou: ${t.message}")
            } finally {
                scaled.recycle()
                data.recycle()
                reply.recycle()
            }
        }
    }
}
