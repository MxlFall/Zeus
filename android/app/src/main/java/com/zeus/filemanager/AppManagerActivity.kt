package com.zeus.filemanager

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

// Gerenciador de aplicativos: lista apps instalados, desinstala (via intent do
// sistema) e instala .apk selecionado via SAF.
class AppManagerActivity : AppCompatActivity() {

    private data class AppInfo(
        val label: String,
        val packageName: String,
        val versionName: String,
        val isSystem: Boolean,
        var size: Long = -1 // -1 = desconhecido
    )

    private lateinit var listView: ListView
    private var apps: List<AppInfo> = emptyList()
    private val reqPickApk = 3001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply {
            text = "📱 Gerenciador de Apps"; textSize = 20f; setPadding(0, 0, 0, 12)
        }
        val installBtn = Button(this).apply { text = "＋ Instalar .apk" }
        listView = ListView(this)
        root.addView(title)
        root.addView(installBtn)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        // Hint sobre uso de StorageStatsManager (tamanho de pacotes)
        val usageHint = TextView(this).apply {
            text = "Para ver o tamanho dos apps, habilite 'Acesso de uso' nas configurações do sistema."
            textSize = 12f
            setPadding(0, 0, 0, 8)
        }
        root.addView(usageHint)

        installBtn.setOnClickListener { pickApk() }
        listView.setOnItemClickListener { _, _, pos, _ ->
            val app = apps[pos]
            if (app.isSystem) {
                toast("App de sistema — requer root para gerenciar")
            } else {
                uninstallApp(app.packageName)
            }
        }
        refreshList()
    }

    // Tamaño de um pacote via StorageStatsManager (acessado por reflection para
    // evitar problemas de API no tempo de compilação). Retorna -1 em falha.
    private fun getPackageSize(packageName: String): Long {
        return try {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return -1L
            val sm = getSystemService(Context.STORAGE_STATS_SERVICE) ?: return -1L
            val uuidDefault = Class.forName("android.os.storage.StorageManager")
                .getField("UUID_DEFAULT").get(null) as java.util.UUID
            val m = sm.javaClass.getMethod(
                "queryStatsForPackage", String::class.java, java.util.UUID::class.java)
            val stats = m.invoke(sm, packageName, uuidDefault)
            stats.javaClass.getMethod("getTotalBytes").invoke(stats) as Long
        } catch (e: Exception) {
            -1L
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 0) return "tamanho desconhecido"
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
        if (bytes < 1024 * 1024 * 1024) return "%.1f MB".format(bytes / 1024.0 / 1024.0)
        return "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    }

    private fun refreshList() {
        val pm = packageManager
        apps = pm.getInstalledApplications(PackageManager.GET_META_DATA).map { ai ->
            val versionName = try {
                pm.getPackageInfo(ai.packageName, 0).versionName ?: "?"
            } catch (e: Exception) { "?" }
            AppInfo(
                label = pm.getApplicationLabel(ai).toString(),
                packageName = ai.packageName,
                versionName = versionName,
                isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            )
        }.sortedBy { it.label.lowercase() }

        renderAdapter()

        // Calcula tamanhos em background (StorageStatsManager pode ser lento)
        Thread {
            apps.forEach { app -> app.size = getPackageSize(app.packageName) }
            runOnUiThread { renderAdapter() }
        }.start()
    }

    private fun renderAdapter() {
        listView.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(p: Int) = apps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convert: View?, parent: android.view.ViewGroup?): View {
                val ctx = this@AppManagerActivity
                val row = convert as? LinearLayout ?: LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(12, 10, 12, 10)
                }
                row.removeAllViews()
                val app = apps[p]
                row.addView(TextView(ctx).apply {
                    text = app.label + if (app.isSystem) "  🔒" else ""
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                })
                val sizeText = if (app.size >= 0) formatSize(app.size) else "calculando..."
                row.addView(TextView(ctx).apply {
                    text = "${app.packageName} • v${app.versionName} • $sizeText"
                    textSize = 12f
                })
                return row
            }
        }
    }

    private fun uninstallApp(packageName: String) {
        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
    }

    private fun pickApk() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.android.package-archive"
        }, reqPickApk)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqPickApk && resultCode == RESULT_OK && data?.data != null) {
            installApk(data.data!!)
        }
    }

    private fun installApk(uri: Uri) {
        try {
            val apkFile = File(cacheDir, "install-${System.currentTimeMillis()}.apk")
            contentResolver.openInputStream(uri)?.use { input ->
                apkFile.outputStream().use { output -> input.copyTo(output) }
            } ?: run { toast("Não foi possível ler o .apk"); return }

            val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
            })
        } catch (e: Exception) {
            toast("Erro ao instalar: ${e.message}")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
