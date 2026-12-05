package com.automind.offlineai.data

data class ModelCatalogItem(
    val id: String,
    val name: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val ramRequirement: String,
    val description: String
)

object ModelCatalog {
    val curated = listOf(
        ModelCatalogItem(
            id = "llama-3-2-1b-q4km",
            name = "Llama 3.2 1B Instruct",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            sizeBytes = 810_000_000L,
            ramRequirement = "3 GB+ RAM",
            description = "Small and responsive for everyday questions"
        ),
        ModelCatalogItem(
            id = "qwen-2-5-1-5b-q4km",
            name = "Qwen 2.5 1.5B Instruct",
            fileName = "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 990_000_000L,
            ramRequirement = "4 GB+ RAM",
            description = "Good multilingual option for Hindi and office work"
        ),
        ModelCatalogItem(
            id = "qwen-2-5-3b-q4km",
            name = "Qwen 2.5 3B Instruct",
            fileName = "Qwen2.5-3B-Instruct-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF/resolve/main/Qwen2.5-3B-Instruct-Q4_K_M.gguf",
            sizeBytes = 1_930_000_000L,
            ramRequirement = "6 GB+ RAM",
            description = "Larger model for more involved reasoning tasks"
        ),
        ModelCatalogItem(
            id = "gemma-2-2b-q4km",
            name = "Gemma 2 2B Instruct",
            fileName = "gemma-2-2b-it-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            sizeBytes = 1_710_000_000L,
            ramRequirement = "5 GB+ RAM",
            description = "Compact instruction model for drafting and summaries"
        )
    )
}
