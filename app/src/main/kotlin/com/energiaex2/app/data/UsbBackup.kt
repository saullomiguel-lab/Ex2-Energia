package com.energiaex2.app.data

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import com.energiaex2.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UsbTarget(
    val label: String,
    val path: String,
    val dir: File,
    val isUsb: Boolean,
    val writable: Boolean,
    val freeBytes: Long,
    val totalBytes: Long,
)

data class ExportResult(
    val ok: Boolean,
    val destPath: String,
    val filesCopied: Int,
    val totalBytes: Long,
    val dbCopied: Boolean,
    val message: String,
)

/**
 * Detecta pendrives USB conectados na central (Android 9 / Flyme Auto) e exporta:
 * 1) Todos os logs de diagnóstico (`diag_logs/`)
 * 2) Cópia limpa do banco SQLite do carro (`energia_ex2.db`) para importar no emulador
 * 3) Dump legível do banco (`db_dump.json`) e manifesto (`backup_manifest.json`)
 */
object UsbBackup {

    fun detectTargets(context: Context): List<UsbTarget> {
        val found = LinkedHashMap<String, UsbTarget>()

        fun consider(file: File?, labelHint: String?, isUsb: Boolean) {
            if (file == null || !file.exists() || !file.isDirectory) return
            val canon = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
            if (canon == "/" || canon.startsWith("/storage/emulated") || canon == "/storage/self") return
            if (found.containsKey(canon)) return
            val writable = probeWritable(file)
            val (free, total) = statSpace(file)
            if (total <= 0L && !writable) return
            val name = labelHint?.takeIf { it.isNotBlank() } ?: file.name.ifBlank { canon }
            found[canon] = UsbTarget(
                label = name,
                path = canon,
                dir = file,
                isUsb = isUsb,
                writable = writable,
                freeBytes = free,
                totalBytes = total,
            )
        }

        // 1) Android StorageManager (volumes removíveis)
        runCatching {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes?.forEach { vol ->
                if (!vol.isRemovable) return@forEach
                val state = runCatching { vol.state }.getOrNull()
                if (state != null && state != Environment.MEDIA_MOUNTED) return@forEach
                val pathFile = runCatching {
                    // API 28: StorageVolume.getPathFile() / getPath() via reflection
                    val m = vol.javaClass.methods.firstOrNull { it.name == "getPathFile" && it.parameterCount == 0 }
                    m?.invoke(vol) as? File
                }.getOrNull() ?: runCatching {
                    val m = vol.javaClass.methods.firstOrNull { it.name == "getPath" && it.parameterCount == 0 }
                    (m?.invoke(vol) as? String)?.let(::File)
                }.getOrNull()
                val desc = runCatching { vol.getDescription(context) }.getOrNull()
                consider(pathFile, desc ?: "Pendrive USB", isUsb = true)
            }
        }

        // 2) Pontos de montagem comuns em centrais Android 9 / Flyme Auto / MediaTek
        listOf("/storage", "/mnt/media_rw", "/mnt").forEach { basePath ->
            val base = File(basePath)
            if (base.exists() && base.isDirectory) {
                base.listFiles()?.forEach { child ->
                    val n = child.name.lowercase(Locale.US)
                    if (n == "emulated" || n == "self" || n == "runtime" || n == "asec" ||
                        n == "obb" || n == "secure" || n == "user" || n == "expand" ||
                        n == "appfuse" || n == "vendor" || n == "product"
                    ) return@forEach
                    val looksUsb = basePath == "/storage" || basePath == "/mnt/media_rw" ||
                        n.contains("usb") || n.contains("udisk") || n.contains("otg") || n.contains("sd")
                    if (looksUsb) consider(child, "Pendrive (${child.name})", isUsb = true)
                }
            }
        }
        listOf("/udisk", "/mnt/udisk", "/mnt/usb_storage", "/storage/udisk").forEach { p ->
            consider(File(p), "Pendrive USB", isUsb = true)
        }

        // 3) /proc/mounts — pega qualquer ponto de montagem vfat/exfat/ntfs/sdfat/fuse removível
        runCatching {
            File("/proc/mounts").readLines().forEach { line ->
                val parts = line.split(' ')
                if (parts.size < 3) return@forEach
                val dev = parts[0]
                val mp = parts[1].replace("\\040", " ")
                val fs = parts[2].lowercase(Locale.US)
                val fsOk = fs in setOf("vfat", "exfat", "ntfs", "sdfat", "fuse", "sdcardfs", "ext4", "f2fs")
                val mpOk = mp.startsWith("/storage/") || mp.startsWith("/mnt/media_rw/") ||
                    mp.contains("usb", true) || mp.contains("udisk", true)
                if (fsOk && mpOk && !mp.startsWith("/storage/emulated") && !mp.startsWith("/storage/self") &&
                    (dev.startsWith("/dev/") || fs == "fuse" || fs == "sdcardfs")
                ) {
                    consider(File(mp), "USB (${File(mp).name})", isUsb = true)
                }
            }
        }

        val list = found.values.sortedWith(compareByDescending<UsbTarget> { it.writable }.thenBy { it.path }).toMutableList()

        // 4) Fallback local (Download interno) útil no emulador ou para puxar via ADB se não houver pendrive
        val dl = runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull()
        if (dl != null) {
            val w = probeWritable(dl)
            val (free, total) = statSpace(dl)
            list.add(
                UsbTarget(
                    label = if (BuildConfig.DEMO) "Pasta Downloads (emulador)" else "Memória interna (Downloads)",
                    path = dl.absolutePath,
                    dir = dl,
                    isUsb = false,
                    writable = w,
                    freeBytes = free,
                    totalBytes = total,
                )
            )
        }
        return list
    }

    /**
     * Executa o backup completo para [target]:
     * - Cria `EnergiaEX2_Backup/ex2_YYYY-MM-DD_HH-mm-ss/`
     * - Compacta logs antigos antes de copiar
     * - Copia todos os arquivos de `diag_logs/`
     * - Copia `energia_ex2.db` (com checkpoint SQLite) para o emulador
     * - Gera `db_dump.json` e `backup_manifest.json`
     */
    fun exportTo(context: Context, db: Db, target: UsbTarget): ExportResult {
        return try {
            // Garante DiagLogger inicializado e snapshot atualizado das métricas antes de exportar
            DiagLogger.init(context)
            DiagLogger.logUiMetricsSnapshot(db, "pre_usb_export")
            DiagLogger.enforceQuota(force = false)

            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val rootFolder = File(target.dir, "EnergiaEX2_Backup")
            val destDir = File(rootFolder, "ex2_$stamp")
            if (!destDir.mkdirs() && !destDir.isDirectory) {
                return ExportResult(
                    ok = false,
                    destPath = destDir.absolutePath,
                    filesCopied = 0,
                    totalBytes = 0L,
                    dbCopied = false,
                    message = "Não foi possível criar a pasta em ${target.path}. Verifique se o pendrive não está somente leitura.",
                )
            }

            val manifestFiles = JSONArray()
            var filesCopied = 0
            var totalBytes = 0L

            // 1) Copiar todos os logs de diagnóstico
            val logsOut = File(destDir, "logs").apply { mkdirs() }
            val logFiles = DiagLogger.logsDir().listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
            for (src in logFiles) {
                val dst = File(logsOut, src.name)
                copyFile(src, dst)
                filesCopied++
                totalBytes += dst.length()
                manifestFiles.put(JSONObject().put("path", "logs/${src.name}").put("bytes", dst.length()))
            }

            // 2) Copiar banco de dados do carro (pronto para usar no emulador)
            val dbOut = File(destDir, "car_data").apply { mkdirs() }
            var dbCopied = false
            runCatching {
                // Força flush do WAL para dentro do arquivo principal energia_ex2.db
                db.writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            }
            val dbFile = context.getDatabasePath("energia_ex2.db")
            if (dbFile.exists()) {
                val dstDb = File(dbOut, "energia_ex2.db")
                copyFile(dbFile, dstDb)
                filesCopied++
                totalBytes += dstDb.length()
                dbCopied = true
                manifestFiles.put(JSONObject().put("path", "car_data/energia_ex2.db").put("bytes", dstDb.length()))
            }
            // Copia eventuais -wal/-shm se ainda existirem com conteúdo
            listOf("energia_ex2.db-wal", "energia_ex2.db-shm").forEach { aux ->
                val f = context.getDatabasePath(aux)
                if (f.exists() && f.length() > 0L) {
                    val dst = File(dbOut, aux)
                    copyFile(f, dst)
                    filesCopied++
                    totalBytes += dst.length()
                    manifestFiles.put(JSONObject().put("path", "car_data/$aux").put("bytes", dst.length()))
                }
            }

            // 3) Gerar dump legível do banco (`car_data/db_dump.json`)
            val dumpJson = buildDbDump(db)
            val dumpFile = File(dbOut, "db_dump.json")
            dumpFile.writeText(dumpJson.toString(2))
            filesCopied++
            totalBytes += dumpFile.length()
            manifestFiles.put(JSONObject().put("path", "car_data/db_dump.json").put("bytes", dumpFile.length()))

            // 3b) Gerar relatório do rastreador de campos (`field_tracker_resumo.txt` e `.json`)
            runCatching {
                val txtFile = File(destDir, "field_tracker_resumo.txt")
                txtFile.writeText(FieldTracker.exportReportText())
                filesCopied++
                totalBytes += txtFile.length()
                manifestFiles.put(JSONObject().put("path", "field_tracker_resumo.txt").put("bytes", txtFile.length()))

                val jsonFile = File(destDir, "field_tracker_report.json")
                jsonFile.writeText(FieldTracker.toJson().toString(2))
                filesCopied++
                totalBytes += jsonFile.length()
                manifestFiles.put(JSONObject().put("path", "field_tracker_report.json").put("bytes", jsonFile.length()))
            }

            // 4) Manifesto
            val manifest = JSONObject().apply {
                put("exportedAt", System.currentTimeMillis())
                put("exportedIso", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()))
                put("appVersion", BuildConfig.VERSION_NAME)
                put("demo", BuildConfig.DEMO)
                put("target", target.path)
                put("isUsb", target.isUsb)
                put("filesCount", filesCopied)
                put("totalBytes", totalBytes)
                put("dbCopied", dbCopied)
                put("files", manifestFiles)
            }
            File(destDir, "backup_manifest.json").writeText(manifest.toString(2))
            filesCopied++

            DiagLogger.logEvent("BACKUP", "exported", JSONObject().apply {
                put("dest", destDir.absolutePath)
                put("files", filesCopied)
                put("bytes", totalBytes)
                put("dbCopied", dbCopied)
            })

            ExportResult(
                ok = true,
                destPath = destDir.absolutePath,
                filesCopied = filesCopied,
                totalBytes = totalBytes,
                dbCopied = dbCopied,
                message = "Backup salvo com sucesso ($filesCopied arquivos · ${fmtBytes(totalBytes)}).",
            )
        } catch (t: Throwable) {
            DiagLogger.logErrorOnce("backup_export_fail", "${t.javaClass.simpleName}: ${t.message}", cooldownMs = 5_000L)
            ExportResult(
                ok = false,
                destPath = target.path,
                filesCopied = 0,
                totalBytes = 0L,
                dbCopied = false,
                message = "Erro ao copiar: ${t.javaClass.simpleName} — ${t.message}",
            )
        }
    }

    private fun buildDbDump(db: Db): JSONObject {
        val out = JSONObject()
        out.put("exportedAt", System.currentTimeMillis())
        out.put("defaultPrice", db.defaultPrice)
        out.put("baseStationRaw", db.baseStationRaw() ?: JSONObject.NULL)
        out.put("baseKwhPrice", db.baseKwhPrice())
        out.put("costPerKm", db.costPerKm() ?: JSONObject.NULL)

        // Settings
        val settingsObj = JSONObject()
        db.readableDatabase.rawQuery("SELECT k, v FROM settings", null).use { c ->
            while (c.moveToNext()) settingsObj.put(c.getString(0), if (c.isNull(1)) JSONObject.NULL else c.getString(1))
        }
        out.put("settings", settingsObj)

        // Stations
        val stArr = JSONArray()
        db.stations().forEach { s ->
            stArr.put(JSONObject().apply {
                put("id", s.id); put("name", s.name); put("price", s.price); put("fee", s.fee)
            })
        }
        out.put("stations", stArr)

        // Charges
        val chArr = JSONArray()
        db.charges().forEach { c ->
            val samples = db.samples(c.id)
            chArr.put(JSONObject().apply {
                put("id", c.id); put("startMs", c.startMs); put("endMs", c.endMs ?: JSONObject.NULL)
                put("type", c.type); put("soc0", c.soc0); put("soc1", c.soc1)
                put("kwh", c.kwh); put("peakKw", c.peakKw); put("endReason", c.endReason ?: JSONObject.NULL)
                put("stationId", c.stationId ?: JSONObject.NULL); put("place", c.place)
                put("paid", c.paid ?: JSONObject.NULL); put("tripPrice", c.tripPrice ?: JSONObject.NULL)
                put("samplesCount", samples.size)
            })
        }
        out.put("charges", chArr)

        // Trips
        val trArr = JSONArray()
        db.trips(limit = 5_000).forEach { t ->
            trArr.put(JSONObject().apply {
                put("id", t.id); put("startMs", t.startMs); put("endMs", t.endMs ?: JSONObject.NULL)
                put("odo0", t.odo0); put("odo1", t.odo1); put("km", t.km)
                put("soc0", t.soc0); put("soc1", t.soc1); put("kwh", t.kwh)
                put("range0", t.range0 ?: JSONObject.NULL); put("range1", t.range1 ?: JSONObject.NULL)
                put("driveSec", t.driveSec); put("ambientC", t.ambientC ?: JSONObject.NULL)
                put("hardAcc", t.hardAcc); put("hardBrk", t.hardBrk); put("launches", t.launches)
                put("launchSum", t.launchSum); put("maxKmh", t.maxKmh)
            })
        }
        out.put("trips", trArr)
        return out
    }

    private fun copyFile(src: File, dst: File) {
        FileInputStream(src).use { inp ->
            FileOutputStream(dst).use { out ->
                inp.copyTo(out, bufferSize = 32_768)
                out.fd.sync()
            }
        }
    }

    private fun probeWritable(dir: File): Boolean = runCatching {
        if (!dir.exists() || !dir.isDirectory) return false
        val probe = File(dir, ".ex2_write_test_${System.currentTimeMillis()}")
        val ok = probe.createNewFile()
        if (ok) probe.delete()
        ok
    }.getOrDefault(false)

    private fun statSpace(dir: File): Pair<Long, Long> = runCatching {
        val sf = StatFs(dir.absolutePath)
        sf.availableBytes to sf.totalBytes
    }.getOrDefault(0L to 0L)

    fun fmtBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(Locale.US, bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.2f MB".format(Locale.US, bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(Locale.US, bytes / (1024.0 * 1024.0 * 1024.0))
    }
}
