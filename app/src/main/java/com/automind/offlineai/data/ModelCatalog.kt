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

    /** Global models that chat well in Hindi / Hinglish on a phone (newest generation first). */
    val curated = listOf(
        ModelCatalogItem(
            id = "qwen3-4b-instruct-2507-q4km",
            name = "Qwen3 4B Instruct 2507 (smartest, recommended)",
            fileName = "Qwen3-4B-Instruct-2507-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/main/Qwen3-4B-Instruct-2507-Q4_K_M.gguf",
            sizeBytes = 2_500_000_000L,
            ramRequirement = "6 GB+ RAM",
            description = "Best answers in Hindi, Hinglish and English that still fit a phone. Great for office work and study.",
            maker = "Alibaba (Qwen)",
            quality = 95
        ),
        ModelCatalogItem(
            id = "qwen3-5-4b-q4km",
            name = "Qwen3.5 4B (newest)",
            fileName = "Qwen3.5-4B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/main/Qwen3.5-4B-Q4_K_M.gguf",
            sizeBytes = 3_000_000_000L,
            ramRequirement = "8 GB+ RAM",
            description = "Newest generation, very strong reasoning. Heavier and a little slower than Qwen3 4B.",
            maker = "Alibaba (Qwen)",
            quality = 93,
            note = "Newest model family: if it does not load, use Qwen3 4B Instruct."
        ),
        ModelCatalogItem(
            id = "gemma-3-4b-q4km",
            name = "Gemma 3 4B Instruct",
            fileName = "gemma-3-4b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/gemma-3-4b-it-GGUF/resolve/main/gemma-3-4b-it-Q4_K_M.gguf",
            sizeBytes = 2_490_000_000L,
            ramRequirement = "6 GB+ RAM",
            description = "Google's model with strong multilingual writing (140+ languages incl. Hindi).",
            maker = "Google",
            quality = 85
        ),
        ModelCatalogItem(
            id = "qwen3-1-7b-q4km",
            name = "Qwen3 1.7B (fast and smart)",
            fileName = "Qwen3-1.7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            sizeBytes = 1_110_000_000L,
            ramRequirement = "4 GB+ RAM",
            description = "Best choice for 4 GB phones: quick replies with decent Hindi.",
            maker = "Alibaba (Qwen)",
            quality = 72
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
            quality = 70
        ),
        ModelCatalogItem(
            id = "qwen-2-5-1-5b-q4km",
            name = "Qwen 2.5 1.5B Instruct",
            fileName = "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 990_000_000L,
            ramRequirement = "3 GB+ RAM",
            description = "Light multilingual model for older phones",
            maker = "Alibaba (Qwen)",
            quality = 60
        ),
        ModelCatalogItem(
            id = "gemma-3-1b-q4km",
            name = "Gemma 3 1B Instruct",
            fileName = "gemma-3-1b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
            sizeBytes = 810_000_000L,
            ramRequirement = "3 GB+ RAM",
            description = "Tiny and quick for simple questions",
            maker = "Google",
            quality = 52
        ),
        ModelCatalogItem(
            id = "qwen-2-5-0-5b-q4km",
            name = "Qwen 2.5 0.5B Instruct (fastest)",
            fileName = "Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 400_000_000L,
            ramRequirement = "2 GB+ RAM",
            description = "Instant replies on any phone, simple questions only",
            maker = "Alibaba (Qwen)",
            quality = 35
        )
    )

    val all: List<ModelCatalogItem> get() = curated + indian

    /** Smartest chat model that comfortably fits this phone's RAM (file + ~600 MB working memory <= 60% of RAM). */
    fun recommended(totalRamBytes: Long): ModelCatalogItem? {
        if (totalRamBytes <= 0L) return curated.minByOrNull { it.sizeBytes }
        return all.filter { it.chatCapable && it.sizeBytes + 600_000_000L <= totalRamBytes * 0.60 }
            .maxByOrNull { it.quality }
            ?: curated.minByOrNull { it.sizeBytes }
    }
}
