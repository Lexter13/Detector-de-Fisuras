package com.example.fisuras

import android.content.Context
import android.graphics.Bitmap
import android.util.Log // Importación necesaria para el Logcat
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

data class CrackResult(
    val type: String,
    val orientation: String,
    val risk: String,
    val confidence: Float
)

class ClassifierHelper(private val context: Context, private val modelName: String) {

    private var tfliteInterpreter: Interpreter? = null
    private val outputBuffer = Array(1) { FloatArray(6) }

    init {
        loadTFLiteModel()
    }

    private fun loadModelFile(): MappedByteBuffer {
        val fileDescriptor = context.assets.openFd(modelName)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    private fun loadTFLiteModel() {
        try {
            val tfliteModel = loadModelFile()
            tfliteInterpreter = Interpreter(tfliteModel)
            Log.i("ClassifierHelper", "Modelo TFLite Básico cargado con éxito.")
        } catch (e: Exception) { // Usa Exception para resolver problemas de 'IOException'
            // 🚨 SOLUCIÓN: Usamos e.printStackTrace() en lugar de e.message para imprimir el detalle
            Log.e("ClassifierHelper", "FATAL ERROR: Fallo al cargar el modelo. Detalle:", e)
            tfliteInterpreter = null
        }
    }

    fun analyzeImage(bitmap: Bitmap): CrackResult? {
        val interpreter = tfliteInterpreter ?: return null

        val resizedBitmap = Bitmap.createScaledBitmap(bitmap, 150, 150, true)
        val inputBuffer = ByteBuffer.allocateDirect(1 * 150 * 150 * 3 * 4)
        inputBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(150 * 150)
        resizedBitmap.getPixels(intValues, 0, resizedBitmap.width, 0, 0, resizedBitmap.width, resizedBitmap.height)

        for (pixelValue in intValues) {
            inputBuffer.putFloat(((pixelValue shr 16 and 0xFF) / 255.0f))
            inputBuffer.putFloat(((pixelValue shr 8 and 0xFF) / 255.0f))
            inputBuffer.putFloat(((pixelValue and 0xFF) / 255.0f))
        }

        interpreter.run(inputBuffer, outputBuffer)

        val outputArray = outputBuffer[0]
        val maxIndex = outputArray.indices.maxByOrNull { outputArray[it] } ?: -1

        if (maxIndex == -1) return null

        val labels = context.assets.open("labels.txt").bufferedReader().useLines { it.toList() }
        val predictedClass = labels.getOrElse(maxIndex) { "Clase Desconocida" }
        val confidence = outputArray[maxIndex]

        val parts = predictedClass.split("_")
        val crackType = parts.getOrNull(0) ?: "Desconocido"
        val orientation = parts.getOrNull(1) ?: "Desconocida"
        val risk = if (crackType == "Estructural") "Alto" else "Medio"

        return CrackResult(crackType, orientation, risk, confidence)
    }

    fun close() {
        tfliteInterpreter?.close()
    }
}