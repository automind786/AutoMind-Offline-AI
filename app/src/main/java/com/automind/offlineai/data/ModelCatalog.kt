package com.automind.offlineai.data

data class ModelCatalogItem(
    val id: String,
    val name: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val ramRequirement: String,
    val description: String,
    /** "India" or "Global" (where the model was made). */
    val origin: String = "Global",
    /** Maker, shown on the card. */
    val maker: String = "",
    /** False for base / text-completion models that cannot follow chat instructions. */
    val chatCapable: Boolean = true,
    /** Higher = better general + Hindi chat quality. Used for the "Best for your phone" pick. */
    val quality: Int = 50,
    val note: String? = null
)

object ModelCatalog {
    /** Made in India. Only models with a real, public GGUF file that runs on a phone are listed. */
    val indian = listOf(
        ModelCatalogItem(
            id = "airavata-7b-q4km",
            name = "Airavata 7B (Hindi)",
            fileName = "airavata.Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/sam749/Airavata-GGUF/resolve/main/airavata.Q4_K_M.gguf",
            sizeBytes = 4_170_000_000L,
            ramRequirement = "8 GB+ RAM",
            description = "Hindi instruction-tuned chat model. Understands Hindi well, but it is large, so replies are slow.",
            origin = "India",
            maker = "AI4Bharat · IIT Madras",
            quality = 62,
            note = "Needs a flagship phone. Slow on 6 GB RAM."
        ),
        ModelCatalogItem(
            id = "sarvam-1-2b-q4km",
            name = "Sarvam-1 2B (10 Indian languages)",
            fileName = "sarvam-1-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/sarvam-1-GGUF/resolve/main/sarvam-1-Q4_K_M.gguf",
            sizeBytes = 1_550_000_000L,
            ramRequirement = "4 GB+ RAM",
            description = "Built for Hindi, Bengali, Tamil, Telugu, Marathi, Gujarati, Kannada, Malayalam, Odia, Punjabi.",
            origin = "India",
            maker = "Sarvam AI",
            chatCapable = false,
            quality = 0,
            note = "Text-completion model, NOT a chatbot: it continues your text instead of answering. Non-commercial licence."
        )
    )

    /** Global models that chat well in Hindi / Hinglish on a phone. */
    val curated = listOf(
        ModelCatalogItem(
            id = "qwen-2-5-0-5b-q4km",
            name = "Qwen 2.5 0.5B Instruct (fastest)",
            fileName = "Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 400_000_000L,
            ramRequirement = "2 GB+ RAM",
            description = "Very fast on any phone, simple questions only",
            maker = "Alibaba",
            quality = 40
        ),
        ModelCatalogItem(
            id = "llama-3-2-1b-q4km",
            name = "Llama 3.2 1B Instruct",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sizeBytes = 810_000_000L,
            ramRequirement = "3 GB+ RAM",
            description = "Small and responsive for everyday questions",
            maker = "Meta",
            quality = 50
        ),
        ModelCatalogItem(
            id = "qwen-2-5-1-5b-q4km",
            name = "Qwen 2.5 1.5B Instruct",
            fileName = "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 990_000_000L,
            ramRequirement = "4 GB+ RAM",
            description = "Good multilingual option for Hindi and office work",
            maker = "Alibaba",
            quality = 75
        ),
        ModelCatalogItem(
            id = "gemma-2-2b-q4km",
            name = "Gemma 2 2B Instruct",
            fileName = "gemma-2-2b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            sizeBytes = 1_710_000_000L,
            ramRequirement = "5 GB+ RAM",
            description = "Compact instruction model for drafting and summaries",
            maker = "Google",
            quality = 70
        ),
        ModelCatalogItem(
            id = "qwen-2-5-3b-q4km",
            name = "Qwen 2.5 3B Instruct",
            fileName = "Qwen2.5-3B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF/resolve/main/Qwen2.5-3B-Instruct-Q4_K_M.gguf",
            sizeBytes = 1_930_000_000L,
            ramRequirement = "6 GB+ RAM",
            description = "Smartest small model here for reasoning and Hindi",
            maker = "Alibaba",
            quality = 90
        ),
        ModelCatalogItem(
            id = "llama-3-2-3b-q4km",
            name = "Llama 3.2 3B Instruct",
            fileName = "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            sizeBytes = 2_020_000_000L,
            ramRequirement = "6 GB+ RAM",
            description = "Strong English and good general chat",
            maker = "Meta",
            quality = 80
        )
    )

    val all: List<ModelCatalogItem> get() = curated + indian
}
