package com.example.fisuras

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var cameraExecutor: ExecutorService
    private var imageCapture: ImageCapture? = null
    private lateinit var classifierHelper: ClassifierHelper

    // UI elements
    private lateinit var viewFinder: PreviewView
    private lateinit var imageViewResult: ImageView
    private lateinit var captureAnalyzeButton: Button
    private lateinit var galleryButton: Button
    private lateinit var resultTypeOrientation: TextView
    private lateinit var resultRisk: TextView
    private lateinit var resultConfidence: TextView

    // Contrato para seleccionar imagen de la galería
    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            try {
                // Obtener bitmap desde la URI de la galería
                val bitmap = MediaStore.Images.Media.getBitmap(this.contentResolver, uri)
                displayAndAnalyzeImage(bitmap)
            } catch (e: IOException) {
                Toast.makeText(this, "Error al cargar la imagen: ${e.message}", Toast.LENGTH_LONG).show()
                Log.e("MainActivity", "Error cargando imagen de galería", e)
            }
        }
    }

    companion object {
        private const val REQUEST_CODE_PERMISSIONS = 10
        private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA)
        private const val TFLITE_MODEL_NAME = "fisuras_model.tflite"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 1. Inicializar UI
        viewFinder = findViewById(R.id.viewFinder)
        imageViewResult = findViewById(R.id.imageViewResult)
        captureAnalyzeButton = findViewById(R.id.capture_analyze_button)
        galleryButton = findViewById(R.id.gallery_button)
        resultTypeOrientation = findViewById(R.id.result_type_orientation)
        resultRisk = findViewById(R.id.result_risk)
        resultConfidence = findViewById(R.id.result_confidence)

        // 2. Inicializar el sistema
        cameraExecutor = Executors.newSingleThreadExecutor()
        classifierHelper = ClassifierHelper(this, TFLITE_MODEL_NAME)

        // 3. Verificar y pedir permisos
        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS)
        }

        // 4. Configurar botones
        captureAnalyzeButton.setOnClickListener {
            captureAnalyzeButton.isEnabled = false
            takePhoto()
        }

        galleryButton.setOnClickListener {
            openGallery()
        }
    }

    // --- LÓGICA DE CÁMARA Y CAPTURA ---

    private fun allPermissionsGranted() = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun startCamera() {
        // Oculta el ImageView y muestra la PreviewView para la cámara en vivo
        imageViewResult.visibility = View.GONE
        viewFinder.visibility = View.VISIBLE

        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setTargetResolution(android.util.Size(150, 150)) // Tamaño de entrada del modelo
                .build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this as LifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
            } catch (exc: Exception) {
                Log.e("CameraX", "Uso de cámara fallido", exc)
                Toast.makeText(this, "Error al iniciar la cámara.", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        imageCapture?.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bitmap = image.toBitmap()
                displayAndAnalyzeImage(bitmap) // Muestra y analiza la imagen tomada
                image.close()
            }
            override fun onError(exception: ImageCaptureException) {
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Error al tomar foto.", Toast.LENGTH_SHORT).show()
                    captureAnalyzeButton.isEnabled = true
                }
            }
        })
    }

    // --- LÓGICA DE GALERÍA ---

    private fun openGallery() {
        pickImage.launch("image/*") // Abre la galería para seleccionar una imagen
    }

    // --- MANEJO DE IMAGEN Y ANÁLISIS ---

    private fun displayAndAnalyzeImage(bitmap: Bitmap) {
        // Detener la cámara si está activa para liberar recursos y evitar conflictos
        // cameraProviderFuture.get().unbindAll() // Esto se haría si tuviéramos acceso directo al cameraProvider

        // Oculta la PreviewView y muestra el ImageView con la imagen
        viewFinder.visibility = View.GONE
        imageViewResult.visibility = View.VISIBLE
        imageViewResult.setImageBitmap(bitmap)

        // Limpiar resultados anteriores
        resultTypeOrientation.text = "Analizando..."
        resultRisk.text = "Nivel de Riesgo: ..."
        resultConfidence.text = "Confianza: ..."
        resultTypeOrientation.setTextColor(ContextCompat.getColor(this, android.R.color.holo_orange_dark))

        cameraExecutor.execute {
            val result = classifierHelper.analyzeImage(bitmap)
            runOnUiThread {
                updateResultsUI(result)
                captureAnalyzeButton.isEnabled = true
            }
        }
    }


    // Función auxiliar para convertir ImageProxy a Bitmap
    private fun ImageProxy.toBitmap(): Bitmap {
        val buffer: ByteBuffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    // --- MANEJO DE RESULTADOS Y UI ---

    private fun updateResultsUI(result: CrackResult?) {
        if (result == null) {
            resultTypeOrientation.text = "Error de IA/Análisis"
            resultRisk.text = "Nivel de Riesgo: FALLO"
            resultConfidence.text = "Confianza: 0.00%"
            resultTypeOrientation.setTextColor(ContextCompat.getColor(this, android.R.color.holo_red_dark))
            return
        }

        val colorResId = if (result.risk == "Alto")
            android.R.color.holo_red_dark
        else
            android.R.color.holo_orange_dark

        resultTypeOrientation.text = "${result.type} con orientación ${result.orientation}"
        resultTypeOrientation.setTextColor(ContextCompat.getColor(this, colorResId))
        resultRisk.text = "Nivel de Riesgo: ${result.risk}"
        resultConfidence.text = "Confianza: ${"%.2f%%".format(result.confidence * 100)}"
    }

    // --- MANEJO DE PERMISOS Y CICLO DE VIDA ---

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_PERMISSIONS && allPermissionsGranted()) {
            startCamera()
        } else if (requestCode == REQUEST_CODE_PERMISSIONS) {
            Toast.makeText(this, "Se necesitan permisos de cámara.", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        classifierHelper.close()
    }
}