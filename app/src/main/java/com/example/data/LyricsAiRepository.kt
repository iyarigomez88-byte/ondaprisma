package com.example.data

sealed interface LyricsAiResult {
    data class RequiresFirebase(val message: String) : LyricsAiResult
}

interface LyricsAiRepository {
    suspend fun requestLyricsForTrack(title: String, artist: String): LyricsAiResult
}

/**
 * Unprovisioned bridge used until Firebase AI Logic setup is confirmed by the user.
 * Never returns fake/mock AI lyrics or calls external endpoints without App Check.
 */
class UnprovisionedLyricsAiRepository : LyricsAiRepository {
    override suspend fun requestLyricsForTrack(title: String, artist: String): LyricsAiResult {
        return LyricsAiResult.RequiresFirebase(
            "Para generar o buscar letras automáticamente con IA (Gemini), confirma la configuración de Firebase AI Logic. Mientras tanto puedes importar un archivo .lrc/.txt o pegar y sincronizar tu letra manualmente."
        )
    }
}
