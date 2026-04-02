package com.example.nanobendercpp

import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.util.Log
import android.os.Environment
import android.content.Intent
import android.net.Uri
import android.provider.Settings

class MainActivity : AppCompatActivity() {

    // JNI
    private external fun loadModel(modelPath: String, nThreads: Int): Boolean
    private external fun generate(prompt: String, maxTokens: Int): String
    private external fun freeModel()

    companion object {
        init { System.loadLibrary("NanoBenderCpp") }

        const val MODEL_FILE = "qwen2.5-3b-instruct-q4_k_m.gguf"
        val N_THREADS = minOf(6, Runtime.getRuntime().availableProcessors())
    }

    private lateinit var btnLoad: Button
    private lateinit var btnGenerate: Button
    private lateinit var etPrompt: EditText
    private lateinit var tvOutput: TextView
    private lateinit var progressBar: ProgressBar

    private var modelLoaded = false

    private fun checkStoragePermissions() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnLoad = findViewById(R.id.btnLoad)
        btnGenerate = findViewById(R.id.btnGenerate)
        etPrompt = findViewById(R.id.etPrompt)
        tvOutput = findViewById(R.id.tvOutput)
        progressBar = findViewById(R.id.progressBar)

        btnLoad.setOnClickListener { loadModelAsync() }
        btnGenerate.setOnClickListener { generateAsync() }

        checkStoragePermissions()

    }

    private fun loadModelAsync() {

        val directory = getExternalFilesDir(null)

        if (directory != null && !directory.exists()) {
            directory.mkdirs()
        }

        val modelFile = File(directory, "Llama-3.2-1B-Instruct-q4_0.gguf")
        val modelPath = modelFile.absolutePath

        Log.d("MODEL_PATH", modelPath)
        Log.d("MODEL_EXISTS", modelFile.exists().toString())
        Log.d("MODEL_SIZE", modelFile.length().toString())
        Log.d("MODEL_DEBUG", "Readable: ${modelFile.canRead()}")
        Log.d("MODEL_DEBUG", "Path: ${modelFile.absolutePath}")

        if (!modelFile.exists()) {
            try {
                val downloadFile = File("/sdcard/Download/$MODEL_FILE")
                if (downloadFile.exists()) {
                    tvOutput.text = "📂 Copiando modelo desde Download..."
                    downloadFile.copyTo(modelFile, overwrite = true)
                }
            } catch (e: Exception) {
                Log.e("MODEL_LOAD", "Failed to copy from Download: ${e.message}")
            }
        }

        if (!modelFile.exists()) {
            tvOutput.text = """
                ❌ Modelo no encontrado
                
                Ruta esperada:
                ${modelFile.absolutePath}
                
                Solución rápida (desde PC):
                adb push $MODEL_FILE ${modelFile.absolutePath}
                
                PATH: ${modelFile.absolutePath}
                EXISTS: ${modelFile.exists()}
                READ: ${modelFile.canRead()}
                SIZE: ${modelFile.length()}
            """.trimIndent()
            return
        }


        lifecycleScope.launch {
            setLoading(true)
            tvOutput.text = "⏳ Cargando modelo...\n\n${modelPath}"

            val ok = withContext(Dispatchers.IO) {
                loadModel(modelPath, N_THREADS)
            }

            modelLoaded = ok

            tvOutput.text = if (ok) {
                "✅ Modelo cargado correctamente\n\nThreads: $N_THREADS"
            } else {
                "❌ Error al cargar modelo\n\nRevisa Logcat"
            }

            setLoading(false)
        }
    }

    private fun generateAsync() {
        if (!modelLoaded) {
            tvOutput.text = "⚠️ Carga el modelo primero"
            return
        }

        val userInput = etPrompt.text.toString().trim()
        if (userInput.isBlank()) return

        val systemPrompt = "".trimIndent()

        val fullPrompt = "$systemPrompt\nUsuario: $userInput\nAsistente:"

        lifecycleScope.launch {
            setLoading(true)
            tvOutput.text = "🤖 Generando..."

            val response = withContext(Dispatchers.IO) {
                generate(fullPrompt, 256)
            }

            tvOutput.text = response
            setLoading(false)
        }
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) android.view.View.VISIBLE else android.view.View.GONE
        btnLoad.isEnabled = !loading
        btnGenerate.isEnabled = !loading
    }

    override fun onDestroy() {
        super.onDestroy()
        if (modelLoaded) freeModel()
    }
}
