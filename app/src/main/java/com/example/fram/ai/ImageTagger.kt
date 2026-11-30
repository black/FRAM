package com.example.fram.ai

import com.example.fram.domain.Tags
import java.io.File

/**
 * Generates descriptive tags for an image.
 * Abstracted so the AI backend can be swapped (or faked in tests).
 */
interface ImageTagger {
    suspend fun tag(image: File): List<String>
}

/**
 * [ImageTagger] backed by a Cactus on-device vision language model.
 *
 * @param modelSlug returns the currently selected model (read on every call
 *                  so switching models in settings takes effect immediately).
 */
class CactusImageTagger(
    private val models: CactusModelService,
    private val modelSlug: () -> String?,
) : ImageTagger {

    override suspend fun tag(image: File): List<String> {
        val slug = modelSlug() ?: throw NoModelSelectedException()
        val raw = models.describeImage(
            slug = slug,
            imagePath = image.absolutePath,
            systemPrompt = SYSTEM_PROMPT,
            userPrompt = USER_PROMPT,
            maxTokens = MAX_TOKENS,
        )
        return Tags.parse(raw, limit = Tags.MAX_AI_TAGS)
    }

    private companion object {
        // ~8 short tags fit in well under 48 tokens; fewer tokens = faster decode.
        const val MAX_TOKENS = 48

        // Prompts are kept short: small VLMs follow terse instructions best.
        const val SYSTEM_PROMPT =
            "You are a photo tagging assistant. You reply only with comma-separated keywords."

        const val USER_PROMPT =
            // Describe the content, without listing category names the model could copy.
            "Describe what you see in this photo with 5 to 8 short keywords, " +
                "one or two words each, separated by commas. Reply with the keywords only."
    }
}

/** Thrown when tagging is requested before a model was chosen in AI settings. */
class NoModelSelectedException : IllegalStateException("Choose an AI model in the AI tab first")
