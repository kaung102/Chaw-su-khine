package com.example.tts

data class VoiceProfile(
    val id: String,
    val displayName: String,
    val genderLabel: String,
    val description: String,
) {
    fun fileUrl(fileName: String): String =
        "https://huggingface.co/YeeNyunn/nara-mini-v1/resolve/main/onnx/$id/$fileName"

    companion object {
        val ALL_VOICES: List<VoiceProfile> = listOf(
            VoiceProfile(
                id = "shoon",
                displayName = "Shoon",
                genderLabel = "Female",
                description = "Clear & expressive Burmese/English narrator",
            ),
            VoiceProfile(
                id = "thazin",
                displayName = "Thazin",
                genderLabel = "Female",
                description = "Warm storytelling voice for drama & romance recaps",
            ),
            VoiceProfile(
                id = "ko-banyar",
                displayName = "Ko Banyar",
                genderLabel = "Male",
                description = "Crisp, balanced movie recap narrator",
            ),
            VoiceProfile(
                id = "htet-myat",
                displayName = "Htet Myat",
                genderLabel = "Male",
                description = "Deep dramatic voice for thriller & action recaps",
            ),
        )

        fun byId(id: String): VoiceProfile =
            ALL_VOICES.firstOrNull { it.id == id } ?: ALL_VOICES.first()
    }
}
