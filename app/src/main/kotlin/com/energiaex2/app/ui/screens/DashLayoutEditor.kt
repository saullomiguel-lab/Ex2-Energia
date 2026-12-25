package com.energiaex2.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.energiaex2.app.R
import com.energiaex2.app.ui.Barlow
import com.energiaex2.app.ui.GeelyFont
import com.energiaex2.app.ui.I18n
import com.energiaex2.app.ui.T
import com.energiaex2.app.ui.Txt

private sealed interface DragPayload {
    data class Module(val module: DashModuleId, val fromSlotId: String?) : DragPayload
    data class WholeSlot(val fromSlotId: String, val label: String, val modules: List<DashModuleId>) : DragPayload
    data object Hero : DragPayload
    data object CarPlay : DragPayload
}

private data class ActiveDrag(
    val payload: DragPayload,
    val pointerRoot: Offset,
)

@Immutable
private data class SkeletonDraft(
    val slots: Map<String, List<DashModuleId>>,
    val heroOnRight: Boolean = false,
    val anchorsOnBottom: Boolean = false,
)

private enum class AnchorHoverKind { NONE, FLIP_SIDES, FLIP_VERTICAL }

/**
 * Construtor visual e modular de layout do Dash EX2.
 * Permite escolher qualquer um dos 6 moldes estruturais (clássicos ou CarPlay 15:7),
 * arrastar módulos para dentro dos espaços, empilhar múltiplas páginas deslizáveis,
 * mover/trocar cards inteiros pelo cabeçalho e reposicionar livremente o card do Veículo EX2
 * e do CarPlay/Android Auto (esquerda/direita e topo/base).
 * Só libera "Concluir" quando todos os espaços estiverem preenchidos.
 */
@Composable
internal fun DashLayoutEditorScreen(
    initialConfig: DashLayoutConfig,
    model: String,
    color: String,
    onCancel: () -> Unit,
    onSave: (DashLayoutConfig) -> Unit,
) {
    // Cache por molde para alternar entre A–F durante a edição sem perder o que já montou
    val draftBySkeleton = remember(initialConfig) {
        mutableStateMapOf<DashSkeleton, SkeletonDraft>().apply {
            DashSkeleton.entries.forEach { sk ->
                put(
                    sk,
                    if (sk == initialConfig.skeleton) {
                        SkeletonDraft(
                            slots = initialConfig.slots,
                            heroOnRight = initialConfig.heroOnRight,
                            anchorsOnBottom = initialConfig.anchorsOnBottom,
                        )
                    } else {
                        SkeletonDraft(slots = sk.defaultSlotMap())
                    }
                )
            }
        }
    }

    var activeSkeleton by remember(initialConfig) { mutableStateOf(initialConfig.skeleton) }
    val currentDraft = draftBySkeleton[activeSkeleton] ?: SkeletonDraft(activeSkeleton.defaultSlotMap())
    val currentSlots = currentDraft.slots
    val heroOnRight = currentDraft.heroOnRight
    val anchorsOnBottom = currentDraft.anchorsOnBottom

    val currentConfig = remember(activeSkeleton, currentDraft) {
        DashLayoutConfig(
            skeleton = activeSkeleton,
            slots = currentDraft.slots,
            heroOnRight = currentDraft.heroOnRight,
            anchorsOnBottom = currentDraft.anchorsOnBottom,
        )
    }

    var selectedSlotId by remember(activeSkeleton) {
        mutableStateOf(activeSkeleton.slots.firstOrNull { currentSlots[it.id].isNullOrEmpty() }?.id)
    }

    // Mapas de hit-test em coordenadas root
    val slotBounds = remember { mutableStateMapOf<String, Rect>() }
    var heroBounds by remember { mutableStateOf<Rect?>(null) }
    var carPlayBounds by remember { mutableStateOf<Rect?>(null) }
    var paletteBounds by remember { mutableStateOf<Rect?>(null) }
    var editorRootOrigin by remember { mutableStateOf(Offset.Zero) }
    var activeDrag by remember { mutableStateOf<ActiveDrag?>(null) }

    fun isTopCompanionSlot(slotId: String): Boolean =
        slotId == "a_top_right" || slotId == "b_top_right" || slotId == "c_top_right"

    val hoveredSlotId: String? = activeDrag?.let { drag ->
        slotBounds.entries.firstOrNull { (_, rect) -> rect.contains(drag.pointerRoot) }?.key
    }
    val hoveredHero: Boolean = activeDrag?.let { drag ->
        heroBounds?.contains(drag.pointerRoot) == true
    } == true
    val hoveredCarPlay: Boolean = activeDrag?.let { drag ->
        activeSkeleton.hasCarPlay && carPlayBounds?.contains(drag.pointerRoot) == true
    } == true
    val hoveredPalette: Boolean = activeDrag?.let { drag ->
        val removable = when (val p = drag.payload) {
            is DragPayload.Module -> p.fromSlotId != null
            is DragPayload.WholeSlot -> true
            else -> false
        }
        removable && (paletteBounds?.contains(drag.pointerRoot) == true)
    } == true

    // Decide qual operação de reposicionamento ocorre ao soltar Hero/CarPlay/WholeSlot
    fun resolveAnchorAction(payload: DragPayload, targetSlot: String?, overHero: Boolean, overCarPlay: Boolean): AnchorHoverKind {
        return when (payload) {
            DragPayload.Hero -> when {
                overCarPlay -> AnchorHoverKind.FLIP_SIDES
                targetSlot != null -> when {
                    activeSkeleton == DashSkeleton.D || activeSkeleton == DashSkeleton.F -> AnchorHoverKind.FLIP_SIDES
                    isTopCompanionSlot(targetSlot) -> AnchorHoverKind.FLIP_SIDES
                    else -> AnchorHoverKind.FLIP_VERTICAL
                }
                else -> AnchorHoverKind.NONE
            }
            DragPayload.CarPlay -> when {
                overHero -> AnchorHoverKind.FLIP_SIDES
                targetSlot != null -> AnchorHoverKind.FLIP_VERTICAL
                else -> AnchorHoverKind.NONE
            }
            is DragPayload.WholeSlot -> when {
                overCarPlay -> AnchorHoverKind.FLIP_VERTICAL
                overHero -> when {
                    activeSkeleton == DashSkeleton.D || activeSkeleton == DashSkeleton.F -> AnchorHoverKind.FLIP_SIDES
                    isTopCompanionSlot(payload.fromSlotId) -> AnchorHoverKind.FLIP_SIDES
                    else -> AnchorHoverKind.FLIP_VERTICAL
                }
                else -> AnchorHoverKind.NONE
            }
            is DragPayload.Module -> AnchorHoverKind.NONE
        }
    }

    val anchorActionNow = activeDrag?.let {
        resolveAnchorAction(it.payload, hoveredSlotId, hoveredHero, hoveredCarPlay)
    } ?: AnchorHoverKind.NONE

    fun updateDraft(transform: (SkeletonDraft) -> SkeletonDraft) {
        val next = transform(currentDraft)
        draftBySkeleton[activeSkeleton] = next
        if (selectedSlotId == null || !next.slots[selectedSlotId].isNullOrEmpty()) {
            selectedSlotId = activeSkeleton.slots.firstOrNull { next.slots[it.id].isNullOrEmpty() }?.id
        }
    }

    fun updateSlots(transform: (MutableMap<String, List<DashModuleId>>) -> Unit) {
        updateDraft { draft ->
            val next = LinkedHashMap<String, List<DashModuleId>>()
            activeSkeleton.slots.forEach { spec ->
                next[spec.id] = (draft.slots[spec.id] ?: emptyList()).toList()
            }
            transform(next)
            draft.copy(slots = next)
        }
    }

    fun flipSides() {
        slotBounds.clear()
        updateDraft { it.copy(heroOnRight = !it.heroOnRight) }
    }

    fun flipVertical() {
        slotBounds.clear()
        updateDraft { it.copy(anchorsOnBottom = !it.anchorsOnBottom) }
    }

    fun swapWholeSlots(slotA: String, slotB: String) {
        if (slotA == slotB) return
        updateSlots { map ->
            val listA = map[slotA] ?: emptyList()
            val listB = map[slotB] ?: emptyList()
            map[slotA] = listB
            map[slotB] = listA
        }
    }

    fun clearSlot(slotId: String) {
        updateSlots { map -> map[slotId] = emptyList() }
        selectedSlotId = slotId
    }

    fun placeModule(module: DashModuleId, targetSlotId: String, fromSlotId: String?) {
        updateSlots { map ->
            if (fromSlotId == targetSlotId) return@updateSlots
            val targetList = (map[targetSlotId] ?: emptyList()).toMutableList()
            val sourceList = if (fromSlotId != null) (map[fromSlotId] ?: emptyList()).toMutableList() else null

            // Troca 1-para-1 inteligente: arrastar o único card de um espaço para outro com 1 card troca os dois!
            if (fromSlotId != null && sourceList != null && sourceList.size == 1 && targetList.size == 1 && targetList[0] != module) {
                val displaced = targetList[0]
                map[targetSlotId] = listOf(module)
                map[fromSlotId] = listOf(displaced)
                return@updateSlots
            }

            // Remove o módulo de qualquer outro espaço onde já estivesse (evita duplicatas confusas)
            map.keys.forEach { sid ->
                if (sid != targetSlotId) {
                    map[sid] = (map[sid] ?: emptyList()).filter { it != module }
                }
            }
            if (module !in targetList) {
                targetList.add(module)
            }
            map[targetSlotId] = targetList
        }
    }

    fun removeModule(slotId: String, module: DashModuleId) {
        updateSlots { map ->
            map[slotId] = (map[slotId] ?: emptyList()).filter { it != module }
        }
        selectedSlotId = slotId
    }

    fun promoteToFirst(slotId: String, module: DashModuleId) {
        updateSlots { map ->
            val list = (map[slotId] ?: emptyList()).toMutableList()
            if (list.remove(module)) {
                list.add(0, module)
                map[slotId] = list
            }
        }
    }

    fun finishDrag() {
        val drag = activeDrag ?: return
        val targetSlot = slotBounds.entries.firstOrNull { (_, rect) -> rect.contains(drag.pointerRoot) }?.key
        val overHero = heroBounds?.contains(drag.pointerRoot) == true
        val overCarPlay = activeSkeleton.hasCarPlay && (carPlayBounds?.contains(drag.pointerRoot) == true)
        val overPal = paletteBounds?.contains(drag.pointerRoot) == true

        when (val p = drag.payload) {
            is DragPayload.Module -> when {
                targetSlot != null -> placeModule(p.module, targetSlot, p.fromSlotId)
                p.fromSlotId != null -> removeModule(p.fromSlotId, p.module)
            }
            is DragPayload.WholeSlot -> {
                val anchorAct = resolveAnchorAction(p, targetSlot, overHero, overCarPlay)
                when {
                    anchorAct == AnchorHoverKind.FLIP_SIDES -> flipSides()
                    anchorAct == AnchorHoverKind.FLIP_VERTICAL -> flipVertical()
                    targetSlot != null && targetSlot != p.fromSlotId -> swapWholeSlots(p.fromSlotId, targetSlot)
                    overPal -> clearSlot(p.fromSlotId)
                }
            }
            DragPayload.Hero, DragPayload.CarPlay -> {
                when (resolveAnchorAction(p, targetSlot, overHero, overCarPlay)) {
                    AnchorHoverKind.FLIP_SIDES -> flipSides()
                    AnchorHoverKind.FLIP_VERTICAL -> flipVertical()
                    AnchorHoverKind.NONE -> {}
                }
            }
        }
        activeDrag = null
    }

    // Rótulo visual dinâmico de cada espaço conforme a orientação atual (heroOnRight / anchorsOnBottom)
    fun visualSlotLabel(spec: DashSlotSpec): String = when (spec.id) {
        "a_top_right", "b_top_right", "c_top_right" -> when {
            !anchorsOnBottom && !heroOnRight -> "Topo direito"
            !anchorsOnBottom && heroOnRight -> "Topo esquerdo"
            anchorsOnBottom && !heroOnRight -> "Base direita"
            else -> "Base esquerda"
        }
        "a_bot_left", "c_bot_left" -> if (anchorsOnBottom) "Topo esquerdo" else "Inferior esquerdo"
        "a_bot_right" -> if (anchorsOnBottom) "Topo direito" else "Inferior direito"
        "c_bot_right" -> "Palco amplo"
        "b_bot_left" -> "Coluna esquerda"
        "b_bot_center" -> "Coluna central"
        "b_bot_right" -> "Coluna direita"
        "d_bot_left", "f_bot_left" -> if (anchorsOnBottom) "Topo esquerdo" else "Base esquerda"
        "d_bot_right", "f_bot_right" -> if (anchorsOnBottom) "Topo direito" else "Base direita"
        "e_bot_1" -> if (anchorsOnBottom) (if (heroOnRight) "Topo direito" else "Topo esquerdo") else (if (heroOnRight) "Base direita" else "Base esquerda")
        "e_bot_2" -> if (anchorsOnBottom) (if (heroOnRight) "Topo esquerdo" else "Topo central") else (if (heroOnRight) "Base esquerda" else "Base central")
        "e_bot_3" -> if (anchorsOnBottom) (if (heroOnRight) "Topo central" else "Topo direito") else (if (heroOnRight) "Base central" else "Base direita")
        else -> spec.label
    }

    val emptyCount = currentConfig.emptySlotCount()
    val canSave = emptyCount == 0
    val placedSet = currentConfig.placedModules()

    Box(
        Modifier
            .fillMaxSize()
            .background(T.c.scr)
            .onGloballyPositioned { editorRootOrigin = it.boundsInRoot().topLeft }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // =========================================================================
            // 1. BARRA SUPERIOR: CANCELAR · SELETOR DE MOLDES (A–F) · PADRÃO / LIMPAR / CONCLUIR
            // =========================================================================
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(T.c.card)
                    .border(1.dp, T.c.line.copy(alpha = 0.5f), RoundedCornerShape(15.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(T.c.card2)
                        .clickable(onClick = onCancel)
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("✕ Cancelar", 12.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                }

                Column(Modifier.padding(end = 2.dp)) {
                    Txt("Editar layout", 13.5.sp, FontWeight.Bold, T.c.ink, family = GeelyFont, maxLines = 1)
                    Txt("Arraste cards e módulos", 9.5.sp, FontWeight.SemiBold, T.c.muted, maxLines = 1)
                }

                // Seletor visual dos 6 moldes estruturais (A–F)
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DashSkeleton.entries.forEach { sk ->
                        val sel = sk == activeSkeleton
                        val accent = if (sk.hasCarPlay) T.c.batt else T.c.blue
                        val dr = draftBySkeleton[sk]
                        Row(
                            Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) accent.copy(alpha = 0.22f) else T.c.card2)
                                .border(
                                    width = if (sel) 1.4.dp else 1.dp,
                                    color = if (sel) accent else T.c.line.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    slotBounds.clear()
                                    heroBounds = null
                                    carPlayBounds = null
                                    activeSkeleton = sk
                                }
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SkeletonMiniWireframe(
                                sk = sk,
                                color = if (sel) accent else T.c.muted,
                                heroOnRight = dr?.heroOnRight == true,
                                anchorsOnBottom = dr?.anchorsOnBottom == true,
                            )
                            Txt(
                                sk.shortTitle,
                                11.sp,
                                FontWeight.Bold,
                                if (sel) T.c.ink else T.c.muted,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Restaurar padrão (módulos + posições originais)
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(T.c.card2)
                        .clickable {
                            slotBounds.clear()
                            draftBySkeleton[activeSkeleton] = SkeletonDraft(
                                slots = activeSkeleton.defaultSlotMap(),
                                heroOnRight = false,
                                anchorsOnBottom = false,
                            )
                            selectedSlotId = null
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("↺ Padrão", 11.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                }

                // Limpar espaços modulares
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(T.c.card2)
                        .clickable {
                            updateDraft { it.copy(slots = activeSkeleton.slots.associate { s -> s.id to emptyList() }) }
                            selectedSlotId = activeSkeleton.slots.firstOrNull()?.id
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt("Limpar", 11.5.sp, FontWeight.Bold, T.c.muted, maxLines = 1)
                }

                // Concluir — só habilita quando todos os espaços têm pelo menos 1 módulo!
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (canSave) T.c.batt else T.c.test.copy(alpha = 0.22f))
                        .border(
                            1.dp,
                            if (canSave) T.c.batt else T.c.test.copy(alpha = 0.65f),
                            RoundedCornerShape(10.dp),
                        )
                        .clickable(enabled = canSave) { onSave(currentConfig) }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(
                        text = if (canSave) "✓ Concluir" else if (emptyCount == 1) "Falta 1 espaço" else "Faltam $emptyCount",
                        size = 12.sp,
                        weight = FontWeight.Bold,
                        color = if (canSave) Color.White else T.c.test,
                        maxLines = 1,
                    )
                }
            }

            // =========================================================================
            // 2. CORPO PRINCIPAL: BANDEJA DE MÓDULOS (ESQ) + PAINEL INTERATIVO (DIR)
            // =========================================================================
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                // Bandeja de Módulos (20 módulos opcionais com filtro por categoria e rolagem fluida)
                var selectedCategory by remember { mutableStateOf(DashModuleCategory.ALL) }
                val filteredModules = remember(selectedCategory) {
                    if (selectedCategory == DashModuleCategory.ALL) DashModuleId.entries
                    else DashModuleId.entries.filter { it.category == selectedCategory }
                }
                Column(
                    Modifier
                        .width(326.dp)
                        .fillMaxHeight()
                        .onGloballyPositioned { paletteBounds = it.boundsInRoot() }
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (hoveredPalette) T.c.miss.copy(alpha = 0.14f) else T.c.card)
                        .border(
                            width = if (hoveredPalette) 2.dp else 1.dp,
                            color = if (hoveredPalette) T.c.miss else T.c.line.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Txt(
                                if (hoveredPalette) {
                                    if (activeDrag?.payload is DragPayload.WholeSlot) "Solte para limpar" else "Solte para remover"
                                } else {
                                    "Módulos do Dash"
                                },
                                13.sp,
                                FontWeight.Bold,
                                if (hoveredPalette) T.c.miss else T.c.ink,
                                family = GeelyFont,
                            )
                            Txt(
                                "Escolha os que quiser · 1+ por espaço",
                                9.5.sp,
                                FontWeight.Medium,
                                T.c.muted,
                                maxLines = 1,
                            )
                        }
                        Txt(
                            "${placedSet.size}/${DashModuleId.entries.size}",
                            11.sp,
                            FontWeight.Bold,
                            T.c.blue,
                            family = Barlow,
                        )
                    }

                    // Filtros rápidos de categoria
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        DashModuleCategory.entries.forEach { cat ->
                            val sel = selectedCategory == cat
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) T.c.blue else T.c.card2)
                                    .clickable { selectedCategory = cat }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Txt(
                                    cat.label,
                                    10.sp,
                                    FontWeight.Bold,
                                    if (sel) Color.White else T.c.muted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    val rows = remember(filteredModules) { filteredModules.chunked(2) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rows.forEach { pair ->
                            Row(
                                Modifier.fillMaxWidth().height(76.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                pair.forEach { mod ->
                                    val inUse = mod in placedSet
                                    val isDraggingThis = (activeDrag?.payload as? DragPayload.Module)?.let {
                                        it.module == mod && it.fromSlotId == null
                                    } == true
                                    PaletteModuleTile(
                                        module = mod,
                                        inUse = inUse,
                                        isDragging = isDraggingThis,
                                        onTap = {
                                            val target = selectedSlotId
                                                ?: activeSkeleton.slots.firstOrNull { currentSlots[it.id].isNullOrEmpty() }?.id
                                                ?: activeSkeleton.slots.lastOrNull()?.id
                                            if (target != null) placeModule(mod, target, fromSlotId = null)
                                        },
                                        onDragStart = { startRoot ->
                                            activeDrag = ActiveDrag(DragPayload.Module(mod, null), pointerRoot = startRoot)
                                        },
                                        onDragDelta = { delta ->
                                            activeDrag = activeDrag?.let { it.copy(pointerRoot = it.pointerRoot + delta) }
                                        },
                                        onDragEnd = { finishDrag() },
                                        onDragCancel = { activeDrag = null },
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Painel Blueprint Interativo (100% reposicionável: Veículo, CarPlay e todos os cards!)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(T.c.card.copy(alpha = 0.65f))
                        .border(1.2.dp, T.c.line.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Cabeçalho informativo + atalhos rápidos de inversão (Lados / Topo-Base)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background((if (activeSkeleton.hasCarPlay) T.c.batt else T.c.blue).copy(alpha = 0.18f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Txt(
                                    "${activeSkeleton.code} · ${activeSkeleton.title}",
                                    11.5.sp,
                                    FontWeight.Bold,
                                    if (activeSkeleton.hasCarPlay) T.c.batt else T.c.blue,
                                    maxLines = 1,
                                )
                            }
                            Txt(
                                "Arraste qualquer card (inclusive Veículo e CarPlay) para reposicionar",
                                10.5.sp,
                                FontWeight.Medium,
                                T.c.muted,
                                maxLines = 1,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (heroOnRight) T.c.blue.copy(alpha = 0.20f) else T.c.card2)
                                    .border(
                                        1.dp,
                                        if (heroOnRight) T.c.blue else T.c.line.copy(alpha = 0.45f),
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable { flipSides() }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Txt("⇄ Lados", 10.5.sp, FontWeight.Bold, if (heroOnRight) T.c.blue else T.c.ink, maxLines = 1)
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (anchorsOnBottom) T.c.blue.copy(alpha = 0.20f) else T.c.card2)
                                    .border(
                                        1.dp,
                                        if (anchorsOnBottom) T.c.blue else T.c.line.copy(alpha = 0.45f),
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable { flipVertical() }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Txt("⇅ Topo/Base", 10.5.sp, FontWeight.Bold, if (anchorsOnBottom) T.c.blue else T.c.ink, maxLines = 1)
                            }
                        }
                    }

                    // Render do molde exato em miniatura viva (reflete heroOnRight & anchorsOnBottom ao vivo!)
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        val slotRenderer: @Composable (DashSlotSpec, Modifier) -> Unit = { spec, mod ->
                            val mods = currentSlots[spec.id] ?: emptyList()
                            val drag = activeDrag
                            val isHovered = hoveredSlotId == spec.id
                            val hoverAction = when {
                                !isHovered || drag == null -> null
                                drag.payload is DragPayload.Module -> when {
                                    drag.payload.fromSlotId == spec.id -> null
                                    mods.isEmpty() -> "Soltar aqui"
                                    drag.payload.fromSlotId != null && (currentSlots[drag.payload.fromSlotId]?.size == 1) && mods.size == 1 -> "⇄ Trocar"
                                    else -> "+ Adicionar página"
                                }
                                drag.payload is DragPayload.WholeSlot -> when {
                                    drag.payload.fromSlotId == spec.id -> null
                                    else -> "⇄ Trocar cards"
                                }
                                drag.payload == DragPayload.Hero || drag.payload == DragPayload.CarPlay -> when (anchorActionNow) {
                                    AnchorHoverKind.FLIP_SIDES -> "⇄ Trocar lado"
                                    AnchorHoverKind.FLIP_VERTICAL -> "⇅ Trocar topo/base"
                                    AnchorHoverKind.NONE -> null
                                }
                                else -> null
                            }
                            val vLabel = visualSlotLabel(spec)
                            BlueprintSlotBox(
                                spec = spec,
                                displayLabel = vLabel,
                                modules = mods,
                                isSelected = selectedSlotId == spec.id,
                                isHovered = isHovered && hoverAction != null,
                                hoverLabel = hoverAction,
                                activeDrag = activeDrag,
                                onSelect = { selectedSlotId = spec.id },
                                onBounds = { rect -> slotBounds[spec.id] = rect },
                                onRemove = { m -> removeModule(spec.id, m) },
                                onPromote = { m -> promoteToFirst(spec.id, m) },
                                onModuleDragStart = { m, startRoot ->
                                    activeDrag = ActiveDrag(DragPayload.Module(m, spec.id), pointerRoot = startRoot)
                                },
                                onSlotDragStart = { startRoot ->
                                    activeDrag = ActiveDrag(DragPayload.WholeSlot(spec.id, vLabel, mods), pointerRoot = startRoot)
                                },
                                onDragDelta = { delta ->
                                    activeDrag = activeDrag?.let { it.copy(pointerRoot = it.pointerRoot + delta) }
                                },
                                onDragEnd = { finishDrag() },
                                onDragCancel = { activeDrag = null },
                                modifier = mod,
                            )
                        }

                        val heroCard: @Composable (String, String, Modifier) -> Unit = { title, sub, mod ->
                            val isDraggingThis = activeDrag?.payload == DragPayload.Hero
                            val hLabel = if (hoveredHero && !isDraggingThis) {
                                when (anchorActionNow) {
                                    AnchorHoverKind.FLIP_SIDES -> "⇄ Trocar lado"
                                    AnchorHoverKind.FLIP_VERTICAL -> "⇅ Trocar topo/base"
                                    AnchorHoverKind.NONE -> null
                                }
                            } else null
                            MovableAnchorPreview(
                                payload = DragPayload.Hero,
                                title = title,
                                subtitle = sub,
                                model = model,
                                color = color,
                                isCarPlay = false,
                                isDragging = isDraggingThis,
                                hoverLabel = hLabel,
                                onBounds = { heroBounds = it },
                                onDragStart = { startRoot -> activeDrag = ActiveDrag(DragPayload.Hero, startRoot) },
                                onDragDelta = { d -> activeDrag = activeDrag?.let { it.copy(pointerRoot = it.pointerRoot + d) } },
                                onDragEnd = { finishDrag() },
                                onDragCancel = { activeDrag = null },
                                modifier = mod,
                            )
                        }

                        val carPlayCard: @Composable (String, String, Modifier) -> Unit = { title, sub, mod ->
                            val isDraggingThis = activeDrag?.payload == DragPayload.CarPlay
                            val hLabel = if (hoveredCarPlay && !isDraggingThis) {
                                when (anchorActionNow) {
                                    AnchorHoverKind.FLIP_SIDES -> "⇄ Trocar lado"
                                    AnchorHoverKind.FLIP_VERTICAL -> "⇅ Trocar topo/base"
                                    AnchorHoverKind.NONE -> null
                                }
                            } else null
                            MovableAnchorPreview(
                                payload = DragPayload.CarPlay,
                                title = title,
                                subtitle = sub,
                                model = model,
                                color = color,
                                isCarPlay = true,
                                isDragging = isDraggingThis,
                                hoverLabel = hLabel,
                                onBounds = { carPlayBounds = it },
                                onDragStart = { startRoot -> activeDrag = ActiveDrag(DragPayload.CarPlay, startRoot) },
                                onDragDelta = { d -> activeDrag = activeDrag?.let { it.copy(pointerRoot = it.pointerRoot + d) } },
                                onDragEnd = { finishDrag() },
                                onDragCancel = { activeDrag = null },
                                modifier = mod,
                            )
                        }

                        when (activeSkeleton) {
                            DashSkeleton.A, DashSkeleton.B, DashSkeleton.C -> {
                                val topSpec = activeSkeleton.slots[0]
                                val heroRow: @Composable (Modifier) -> Unit = { m ->
                                    Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!heroOnRight) {
                                            heroCard("Veículo EX2", "Marchas · Velocidade · Autonomia", Modifier.weight(0.67f).fillMaxHeight())
                                            slotRenderer(topSpec, Modifier.weight(0.33f).fillMaxHeight())
                                        } else {
                                            slotRenderer(topSpec, Modifier.weight(0.33f).fillMaxHeight())
                                            heroCard("Veículo EX2", "Marchas · Velocidade · Autonomia", Modifier.weight(0.67f).fillMaxHeight())
                                        }
                                    }
                                }
                                val modularRow: @Composable (Modifier) -> Unit = { m ->
                                    Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        when (activeSkeleton) {
                                            DashSkeleton.A -> {
                                                slotRenderer(DashSkeleton.A.slots[1], Modifier.weight(0.47f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.A.slots[2], Modifier.weight(0.53f).fillMaxHeight())
                                            }
                                            DashSkeleton.B -> {
                                                slotRenderer(DashSkeleton.B.slots[1], Modifier.weight(0.28f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.B.slots[2], Modifier.weight(0.425f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.B.slots[3], Modifier.weight(0.295f).fillMaxHeight())
                                            }
                                            else -> {
                                                slotRenderer(DashSkeleton.C.slots[1], Modifier.weight(0.33f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.C.slots[2], Modifier.weight(0.67f).fillMaxHeight())
                                            }
                                        }
                                    }
                                }
                                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!anchorsOnBottom) {
                                        heroRow(Modifier.fillMaxWidth().weight(0.51f))
                                        modularRow(Modifier.fillMaxWidth().weight(0.49f))
                                    } else {
                                        modularRow(Modifier.fillMaxWidth().weight(0.49f))
                                        heroRow(Modifier.fillMaxWidth().weight(0.51f))
                                    }
                                }
                            }

                            DashSkeleton.D -> {
                                val heroSidebar: @Composable (Modifier) -> Unit = { m ->
                                    heroCard("Veículo EX2 + Condução", "Coluna vertical completa", m)
                                }
                                val cpColumn: @Composable (Modifier) -> Unit = { m ->
                                    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val cardsStrip: @Composable (Modifier) -> Unit = { sm ->
                                            Row(sm, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                slotRenderer(DashSkeleton.D.slots[0], Modifier.weight(0.615f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.D.slots[1], Modifier.weight(0.385f).fillMaxHeight())
                                            }
                                        }
                                        if (!anchorsOnBottom) {
                                            carPlayCard("CarPlay / Android Auto", "Projeção nativa 15:7 · 60 FPS", Modifier.fillMaxWidth().weight(0.65f))
                                            cardsStrip(Modifier.fillMaxWidth().weight(0.35f))
                                        } else {
                                            cardsStrip(Modifier.fillMaxWidth().weight(0.35f))
                                            carPlayCard("CarPlay / Android Auto", "Projeção nativa 15:7 · 60 FPS", Modifier.fillMaxWidth().weight(0.65f))
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!heroOnRight) {
                                        heroSidebar(Modifier.weight(0.334f).fillMaxHeight())
                                        cpColumn(Modifier.weight(0.666f).fillMaxHeight())
                                    } else {
                                        cpColumn(Modifier.weight(0.666f).fillMaxHeight())
                                        heroSidebar(Modifier.weight(0.334f).fillMaxHeight())
                                    }
                                }
                            }

                            DashSkeleton.E -> {
                                val anchorRow: @Composable (Modifier) -> Unit = { m ->
                                    Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!heroOnRight) {
                                            heroCard("Veículo EX2", "Autonomias · Bateria", Modifier.weight(0.352f).fillMaxHeight())
                                            carPlayCard("CarPlay / Android Auto", "Projeção nativa 15:7 · 60 FPS", Modifier.weight(0.648f).fillMaxHeight())
                                        } else {
                                            carPlayCard("CarPlay / Android Auto", "Projeção nativa 15:7 · 60 FPS", Modifier.weight(0.648f).fillMaxHeight())
                                            heroCard("Veículo EX2", "Autonomias · Bateria", Modifier.weight(0.352f).fillMaxHeight())
                                        }
                                    }
                                }
                                val cardsRow: @Composable (Modifier) -> Unit = { m ->
                                    Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!heroOnRight) {
                                            slotRenderer(DashSkeleton.E.slots[0], Modifier.weight(0.352f).fillMaxHeight())
                                            slotRenderer(DashSkeleton.E.slots[1], Modifier.weight(0.398f).fillMaxHeight())
                                            slotRenderer(DashSkeleton.E.slots[2], Modifier.weight(0.250f).fillMaxHeight())
                                        } else {
                                            slotRenderer(DashSkeleton.E.slots[1], Modifier.weight(0.398f).fillMaxHeight())
                                            slotRenderer(DashSkeleton.E.slots[2], Modifier.weight(0.250f).fillMaxHeight())
                                            slotRenderer(DashSkeleton.E.slots[0], Modifier.weight(0.352f).fillMaxHeight())
                                        }
                                    }
                                }
                                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!anchorsOnBottom) {
                                        anchorRow(Modifier.fillMaxWidth().weight(0.63f))
                                        cardsRow(Modifier.fillMaxWidth().weight(0.37f))
                                    } else {
                                        cardsRow(Modifier.fillMaxWidth().weight(0.37f))
                                        anchorRow(Modifier.fillMaxWidth().weight(0.63f))
                                    }
                                }
                            }

                            DashSkeleton.F -> {
                                val heroSidebar: @Composable (Modifier) -> Unit = { m ->
                                    heroCard("Veículo EX2", "Sidebar enxuta", m)
                                }
                                val cpColumn: @Composable (Modifier) -> Unit = { m ->
                                    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val cardsStrip: @Composable (Modifier) -> Unit = { sm ->
                                            Row(sm, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                slotRenderer(DashSkeleton.F.slots[0], Modifier.weight(0.615f).fillMaxHeight())
                                                slotRenderer(DashSkeleton.F.slots[1], Modifier.weight(0.385f).fillMaxHeight())
                                            }
                                        }
                                        if (!anchorsOnBottom) {
                                            carPlayCard("CarPlay / Android Auto Máximo", "Área máxima 15:7 · 60 FPS", Modifier.fillMaxWidth().weight(0.68f))
                                            cardsStrip(Modifier.fillMaxWidth().weight(0.32f))
                                        } else {
                                            cardsStrip(Modifier.fillMaxWidth().weight(0.32f))
                                            carPlayCard("CarPlay / Android Auto Máximo", "Área máxima 15:7 · 60 FPS", Modifier.fillMaxWidth().weight(0.68f))
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!heroOnRight) {
                                        heroSidebar(Modifier.weight(0.278f).fillMaxHeight())
                                        cpColumn(Modifier.weight(0.722f).fillMaxHeight())
                                    } else {
                                        cpColumn(Modifier.weight(0.722f).fillMaxHeight())
                                        heroSidebar(Modifier.weight(0.278f).fillMaxHeight())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // =========================================================================
        // 3. CARTÃO FLUTUANTE (GHOST) QUE SEGUE O DEDO A 60 FPS DURANTE O ARRASTE
        // =========================================================================
        activeDrag?.let { drag ->
            val rel = drag.pointerRoot - editorRootOrigin
            val hasValidAction = when (drag.payload) {
                is DragPayload.Module -> hoveredSlotId != null && hoveredSlotId != drag.payload.fromSlotId
                is DragPayload.WholeSlot -> anchorActionNow != AnchorHoverKind.NONE ||
                    (hoveredSlotId != null && hoveredSlotId != drag.payload.fromSlotId)
                DragPayload.Hero, DragPayload.CarPlay -> anchorActionNow != AnchorHoverKind.NONE
            }
            val ghostAccent = when {
                hoveredPalette -> T.c.miss
                hasValidAction -> T.c.batt
                else -> T.c.blue
            }
            val ghostTitle = when (val p = drag.payload) {
                is DragPayload.Module -> p.module.title
                is DragPayload.WholeSlot -> p.label
                DragPayload.Hero -> "Veículo EX2"
                DragPayload.CarPlay -> "CarPlay / Android Auto"
            }
            val ghostSub = when (val p = drag.payload) {
                is DragPayload.Module -> when {
                    hoveredPalette -> "Solte para remover"
                    hoveredSlotId != null -> "Solte para encaixar"
                    else -> "Arraste até um espaço"
                }
                is DragPayload.WholeSlot -> when {
                    hoveredPalette -> "Solte para limpar"
                    anchorActionNow == AnchorHoverKind.FLIP_SIDES -> "Solte para trocar lado"
                    anchorActionNow == AnchorHoverKind.FLIP_VERTICAL -> "Solte para trocar topo/base"
                    hoveredSlotId != null && hoveredSlotId != p.fromSlotId -> "Solte para trocar cards"
                    else -> "Arraste até outro card"
                }
                DragPayload.Hero, DragPayload.CarPlay -> when (anchorActionNow) {
                    AnchorHoverKind.FLIP_SIDES -> "Solte para trocar lado"
                    AnchorHoverKind.FLIP_VERTICAL -> "Solte para trocar topo/base"
                    AnchorHoverKind.NONE -> "Arraste para outro lado ou faixa"
                }
            }
            val ghostIcon = when (val p = drag.payload) {
                is DragPayload.Module -> p.module.iconRes
                is DragPayload.WholeSlot -> p.modules.firstOrNull()?.iconRes ?: R.drawable.ic_geely_shortcuts
                DragPayload.Hero -> R.drawable.ic_geely_drive
                DragPayload.CarPlay -> R.drawable.ic_geely_carplay
            }

            Row(
                Modifier
                    .zIndex(100f)
                    .graphicsLayer {
                        translationX = rel.x - 115f
                        translationY = rel.y - 38f
                        scaleX = 1.05f
                        scaleY = 1.05f
                        shadowElevation = 18f
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(T.c.card)
                    .border(2.dp, ghostAccent, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ghostAccent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(ghostIcon),
                        contentDescription = null,
                        tint = ghostAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column {
                    Txt(ghostTitle, 13.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                    Txt(ghostSub, 10.sp, FontWeight.SemiBold, ghostAccent, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PaletteModuleTile(
    module: DashModuleId,
    inUse: Boolean,
    isDragging: Boolean,
    onTap: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tileOrigin by remember { mutableStateOf(Offset.Zero) }
    val curStart by rememberUpdatedState(onDragStart)
    val curDelta by rememberUpdatedState(onDragDelta)
    val curEnd by rememberUpdatedState(onDragEnd)
    val curCancel by rememberUpdatedState(onDragCancel)
    val accent = if (inUse) T.c.batt else T.c.blue

    Column(
        modifier
            .onGloballyPositioned { tileOrigin = it.boundsInRoot().topLeft }
            .alpha(if (isDragging) 0.35f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (inUse) T.c.card2.copy(alpha = 0.58f) else T.c.card2)
            .border(
                1.dp,
                if (inUse) T.c.batt.copy(alpha = 0.35f) else T.c.line.copy(alpha = 0.55f),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onTap)
            .pointerInput(module) {
                detectDragGestures(
                    onDragStart = { localOffset -> curStart(tileOrigin + localOffset) },
                    onDragEnd = { curEnd() },
                    onDragCancel = { curCancel() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        curDelta(dragAmount)
                    },
                )
            }
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(module.iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
            }
            if (inUse) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(T.c.batt.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Txt("No painel", 8.5.sp, FontWeight.Bold, T.c.batt, maxLines = 1)
                }
            } else {
                Txt("⠿", 12.sp, FontWeight.Bold, T.c.muted.copy(alpha = 0.6f))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Txt(module.shortTitle, 12.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
            Txt(module.subtitle, 9.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
        }
    }
}

@Composable
private fun BlueprintSlotBox(
    spec: DashSlotSpec,
    displayLabel: String,
    modules: List<DashModuleId>,
    isSelected: Boolean,
    isHovered: Boolean,
    hoverLabel: String?,
    activeDrag: ActiveDrag?,
    onSelect: () -> Unit,
    onBounds: (Rect) -> Unit,
    onRemove: (DashModuleId) -> Unit,
    onPromote: (DashModuleId) -> Unit,
    onModuleDragStart: (DashModuleId, Offset) -> Unit,
    onSlotDragStart: (Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEmpty = modules.isEmpty()
    val isDraggingWholeSlot = (activeDrag?.payload as? DragPayload.WholeSlot)?.fromSlotId == spec.id
    val curModStart by rememberUpdatedState(onModuleDragStart)
    val curSlotStart by rememberUpdatedState(onSlotDragStart)
    val curDragDelta by rememberUpdatedState(onDragDelta)
    val curDragEnd by rememberUpdatedState(onDragEnd)
    val curDragCancel by rememberUpdatedState(onDragCancel)

    var headerOrigin by remember { mutableStateOf(Offset.Zero) }

    val borderCol = when {
        isHovered -> T.c.batt
        isEmpty && isSelected -> T.c.blue
        isEmpty -> T.c.test.copy(alpha = 0.80f)
        isSelected -> T.c.blue.copy(alpha = 0.75f)
        else -> T.c.line.copy(alpha = 0.65f)
    }
    val bgCol = when {
        isHovered -> T.c.batt.copy(alpha = 0.16f)
        isEmpty -> if (isSelected) T.c.blue.copy(alpha = 0.08f) else T.c.card2.copy(alpha = 0.38f)
        else -> T.c.card
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) }

    Box(
        modifier
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .alpha(if (isDraggingWholeSlot) 0.35f else 1f)
            .clip(RoundedCornerShape(14.dp))
            .background(bgCol)
            .clickable(onClick = onSelect)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeW = if (isHovered || isEmpty) 2.dp.toPx() else 1.2.dp.toPx()
            val inset = strokeW / 2f
            drawRoundRect(
                color = borderCol,
                topLeft = Offset(inset, inset),
                size = Size(size.width - strokeW, size.height - strokeW),
                cornerRadius = CornerRadius(14.dp.toPx()),
                style = Stroke(width = strokeW, pathEffect = if (isEmpty && !isHovered) dashEffect else null),
            )
        }

        Column(
            Modifier.fillMaxSize().padding(9.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Cabeçalho arrastável do espaço — arrastar aqui move/troca o CARD INTEIRO (todas as páginas juntas)!
            Row(
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { headerOrigin = it.boundsInRoot().topLeft }
                    .pointerInput(spec.id) {
                        detectDragGestures(
                            onDragStart = { local -> curSlotStart(headerOrigin + local) },
                            onDragEnd = { curDragEnd() },
                            onDragCancel = { curDragCancel() },
                            onDrag = { ch, d ->
                                ch.consume()
                                curDragDelta(d)
                            },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Txt("⠿", 11.sp, FontWeight.Bold, if (isEmpty) T.c.test else T.c.muted.copy(alpha = 0.75f))
                    Txt(
                        I18n.t(displayLabel).uppercase(),
                        9.5.sp,
                        FontWeight.Bold,
                        if (isEmpty) T.c.test else T.c.muted,
                        maxLines = 1,
                    )
                }
                if (modules.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(modules.size.coerceAtMost(7)) { idx ->
                            Box(
                                Modifier
                                    .width(if (idx == 0) 14.dp else 5.dp)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(if (idx == 0) T.c.ink else T.c.muted.copy(alpha = 0.4f))
                            )
                        }
                    }
                } else if (isEmpty) {
                    Txt("Obrigatório", 9.sp, FontWeight.Bold, T.c.test, maxLines = 1)
                }
            }

            if (isEmpty) {
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background((if (isSelected) T.c.blue else T.c.test).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("+", 18.sp, FontWeight.Bold, if (isSelected) T.c.blue else T.c.test)
                    }
                    Spacer(Modifier.height(4.dp))
                    Txt(
                        if (isSelected) "Arraste ou toque num módulo" else "Arraste um módulo aqui",
                        10.5.sp,
                        FontWeight.SemiBold,
                        T.c.muted,
                        align = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            } else if (modules.size == 1) {
                val single = modules[0]
                val draggingThis = (activeDrag?.payload as? DragPayload.Module)?.let {
                    it.module == single && it.fromSlotId == spec.id
                } == true
                var chipOrigin by remember { mutableStateOf(Offset.Zero) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 5.dp)
                        .onGloballyPositioned { chipOrigin = it.boundsInRoot().topLeft }
                        .alpha(if (draggingThis) 0.35f else 1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(T.c.card2.copy(alpha = 0.85f))
                        .border(1.dp, T.c.line.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                        .pointerInput(spec.id, single) {
                            detectDragGestures(
                                onDragStart = { local -> curModStart(single, chipOrigin + local) },
                                onDragEnd = { curDragEnd() },
                                onDragCancel = { curDragCancel() },
                                onDrag = { ch, d ->
                                    ch.consume()
                                    curDragDelta(d)
                                },
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(T.c.blue.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(single.iconRes),
                            contentDescription = null,
                            tint = T.c.blue,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Txt(single.title, 12.5.sp, FontWeight.Bold, T.c.ink, maxLines = 1)
                        Txt("⠿ Arraste para mover/trocar", 9.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
                    }
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(T.c.miss.copy(alpha = 0.18f))
                            .clickable { onRemove(single) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Txt("×", 15.sp, FontWeight.Bold, T.c.miss)
                    }
                }
            } else {
                // Múltiplas páginas deslizáveis dentro do mesmo espaço (2 colunas compactas)
                val rows = remember(modules) { modules.chunked(2) }
                Column(
                    Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    rows.take(4).forEachIndexed { rIdx, pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            pair.forEachIndexed { cIdx, mod ->
                                val globalIdx = rIdx * 2 + cIdx
                                val draggingThis = (activeDrag?.payload as? DragPayload.Module)?.let {
                                    it.module == mod && it.fromSlotId == spec.id
                                } == true
                                var chipOrigin by remember { mutableStateOf(Offset.Zero) }
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .height(27.dp)
                                        .onGloballyPositioned { chipOrigin = it.boundsInRoot().topLeft }
                                        .alpha(if (draggingThis) 0.35f else 1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (globalIdx == 0) T.c.blue.copy(alpha = 0.22f) else T.c.card2)
                                        .border(
                                            1.dp,
                                            if (globalIdx == 0) T.c.blue.copy(alpha = 0.6f) else T.c.line.copy(alpha = 0.4f),
                                            RoundedCornerShape(8.dp),
                                        )
                                        .clickable { if (globalIdx != 0) onPromote(mod) }
                                        .pointerInput(spec.id, mod) {
                                            detectDragGestures(
                                                onDragStart = { local -> curModStart(mod, chipOrigin + local) },
                                                onDragEnd = { curDragEnd() },
                                                onDragCancel = { curDragCancel() },
                                                onDrag = { ch, d ->
                                                    ch.consume()
                                                    curDragDelta(d)
                                                },
                                            )
                                        }
                                        .padding(horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        painterResource(mod.iconRes),
                                        contentDescription = null,
                                        tint = if (globalIdx == 0) T.c.blue else T.c.ink,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Txt(
                                        mod.shortTitle,
                                        10.sp,
                                        FontWeight.Bold,
                                        T.c.ink,
                                        Modifier.weight(1f),
                                        maxLines = 1,
                                    )
                                    Box(
                                        Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(T.c.miss.copy(alpha = 0.20f))
                                            .clickable { onRemove(mod) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Txt("×", 11.sp, FontWeight.Bold, T.c.miss)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Overlay de confirmação ao passar arrastando por cima deste espaço
        if (isHovered && hoverLabel != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(T.c.batt.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(T.c.batt)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Txt(hoverLabel, 11.5.sp, FontWeight.Bold, Color.White, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MovableAnchorPreview(
    payload: DragPayload,
    title: String,
    subtitle: String,
    model: String,
    color: String,
    isCarPlay: Boolean,
    isDragging: Boolean,
    hoverLabel: String?,
    onBounds: (Rect) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    val curStart by rememberUpdatedState(onDragStart)
    val curDelta by rememberUpdatedState(onDragDelta)
    val curEnd by rememberUpdatedState(onDragEnd)
    val curCancel by rememberUpdatedState(onDragCancel)

    val isHovered = hoverLabel != null
    val accent = when {
        isHovered -> T.c.batt
        isCarPlay -> T.c.batt
        else -> T.c.blue
    }
    Box(
        modifier
            .onGloballyPositioned {
                val rect = it.boundsInRoot()
                boxOrigin = rect.topLeft
                onBounds(rect)
            }
            .alpha(if (isDragging) 0.35f else 1f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCarPlay) Color(0xFF0A1118) else T.c.card2.copy(alpha = 0.78f))
            .border(
                width = if (isHovered) 2.dp else 1.2.dp,
                color = if (isHovered) T.c.batt else accent.copy(alpha = 0.38f),
                shape = RoundedCornerShape(14.dp),
            )
            .pointerInput(payload) {
                detectDragGestures(
                    onDragStart = { local -> curStart(boxOrigin + local) },
                    onDragEnd = { curEnd() },
                    onDragCancel = { curCancel() },
                    onDrag = { ch, d ->
                        ch.consume()
                        curDelta(d)
                    },
                )
            }
            .padding(10.dp),
    ) {
        // Selo discreto indicando que também é arrastável!
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .clip(RoundedCornerShape(99.dp))
                .background(accent.copy(alpha = if (isCarPlay) 0.24f else 0.14f))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Txt("⠿ Mover", 9.sp, FontWeight.Bold, if (isCarPlay) Color(0xFF86EFAC) else accent, maxLines = 1)
        }

        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (isCarPlay) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_geely_carplay), null, tint = Color.White, modifier = Modifier.size(22.dp))
                    Icon(painterResource(R.drawable.ic_geely_android_auto), null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(6.dp))
                Txt(title, 13.5.sp, FontWeight.Bold, Color.White, family = GeelyFont, maxLines = 1)
                Txt(subtitle, 10.sp, FontWeight.Medium, Color(0xAAFFFFFF), maxLines = 1)
            } else {
                Image(
                    painter = painterResource(carPhotoRes(model, color)),
                    contentDescription = "Geely EX2",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.weight(1f, fill = false).height(76.dp),
                )
                Spacer(Modifier.height(4.dp))
                Txt(title, 12.sp, FontWeight.Bold, T.c.ink, family = GeelyFont, maxLines = 1)
                Txt(subtitle, 9.5.sp, FontWeight.Medium, T.c.muted, maxLines = 1)
            }
        }

        if (isHovered && hoverLabel != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(T.c.batt.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(T.c.batt)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Txt(hoverLabel, 11.5.sp, FontWeight.Bold, Color.White, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun SkeletonMiniWireframe(
    sk: DashSkeleton,
    color: Color,
    heroOnRight: Boolean = false,
    anchorsOnBottom: Boolean = false,
) {
    Canvas(Modifier.size(26.dp, 16.dp)) {
        val w = size.width
        val h = size.height
        val g = 1.6.dp.toPx()
        val r = CornerRadius(1.5.dp.toPx())
        fun box(x: Float, y: Float, bw: Float, bh: Float, alpha: Float = 0.9f) {
            drawRoundRect(color.copy(alpha = alpha), Offset(x, y), Size(bw, bh), r)
        }
        when (sk) {
            DashSkeleton.A, DashSkeleton.B, DashSkeleton.C -> {
                val heroH = (h - g) * 0.5f
                val modH = h - g - heroH
                val heroY = if (!anchorsOnBottom) 0f else modH + g
                val modY = if (!anchorsOnBottom) heroH + g else 0f
                val heroW = (w - g) * 0.65f
                val sideW = w - g - heroW
                if (!heroOnRight) {
                    box(0f, heroY, heroW, heroH, 0.45f)
                    box(heroW + g, heroY, sideW, heroH)
                } else {
                    box(0f, heroY, sideW, heroH)
                    box(sideW + g, heroY, heroW, heroH, 0.45f)
                }
                when (sk) {
                    DashSkeleton.A -> {
                        box(0f, modY, (w - g) * 0.48f, modH)
                        box((w - g) * 0.48f + g, modY, (w - g) * 0.52f, modH)
                    }
                    DashSkeleton.B -> {
                        val bw = (w - 2 * g) / 3f
                        box(0f, modY, bw, modH); box(bw + g, modY, bw, modH); box(2 * (bw + g), modY, bw, modH)
                    }
                    else -> {
                        box(0f, modY, (w - g) * 0.32f, modH)
                        box((w - g) * 0.32f + g, modY, (w - g) * 0.68f, modH)
                    }
                }
            }
            DashSkeleton.D, DashSkeleton.F -> {
                val lw = (w - g) * (if (sk == DashSkeleton.F) 0.27f else 0.34f)
                val rw = w - g - lw
                val heroX = if (!heroOnRight) 0f else rw + g
                val cpX = if (!heroOnRight) lw + g else 0f
                val cpH = (h - g) * (if (sk == DashSkeleton.F) 0.72f else 0.65f)
                val modH = h - g - cpH
                val cpY = if (!anchorsOnBottom) 0f else modH + g
                val modY = if (!anchorsOnBottom) cpH + g else 0f
                box(heroX, 0f, lw, h, 0.45f)
                box(cpX, cpY, rw, cpH, if (sk == DashSkeleton.F) 0.85f else 0.7f)
                box(cpX, modY, (rw - g) * 0.6f, modH)
                box(cpX + (rw - g) * 0.6f + g, modY, (rw - g) * 0.4f, modH)
            }
            DashSkeleton.E -> {
                val ancH = (h - g) * 0.64f
                val modH = h - g - ancH
                val ancY = if (!anchorsOnBottom) 0f else modH + g
                val modY = if (!anchorsOnBottom) ancH + g else 0f
                val lw = (w - g) * 0.35f
                val cpW = w - g - lw
                if (!heroOnRight) {
                    box(0f, ancY, lw, ancH, 0.45f)
                    box(lw + g, ancY, cpW, ancH, 0.7f)
                } else {
                    box(0f, ancY, cpW, ancH, 0.7f)
                    box(cpW + g, ancY, lw, ancH, 0.45f)
                }
                val bw = (w - 2 * g) / 3f
                box(0f, modY, bw, modH); box(bw + g, modY, bw, modH); box(2 * (bw + g), modY, bw, modH)
            }
        }
    }
}
