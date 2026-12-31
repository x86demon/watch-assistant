package dev.watchvoice.assistant

/** native/voice.c */
internal object Native {
    init { System.getProperty("voice.lib")?.let { System.load(it) } ?: System.loadLibrary("voice") }

    @JvmStatic external fun load(asr: String, vad: String, lid: ByteArray, vadData: ByteArray, threads: Int): Long
    @JvmStatic external fun free(models: Long)
    @JvmStatic external fun speech(models: Long, pcm: FloatArray): Int
    @JvmStatic external fun language(models: Long, pcm: FloatArray, among: String): String?
    @JvmStatic external fun words(models: Long, pcm: FloatArray, language: String): ByteArray
    @JvmStatic external fun decoder(): Long
    @JvmStatic external fun freeDecoder(decoder: Long)
    @JvmStatic external fun decode(decoder: Long, packet: ByteArray): FloatArray
}
