package com.salva.ivy.classifier

/**
 * The classification engine boundary. IVY's SMS pipeline, alert policy, and UI
 * depend only on this interface — never on a concrete implementation — so the
 * engine can be swapped (e.g. for an on-device LLM via ML Kit GenAI / a bundled
 * TFLite model / a future cloud fallback the user opts into) without touching
 * anything downstream.
 *
 * V1 ships [RuleBasedWorkClassifier]: a fully on-device, semantic-ish scorer
 * (see its file for why it's not pure keyword matching, and its limitations).
 */
interface WorkClassifier {
    suspend fun classify(
        message: String,
        senderClassification: SenderClassification,
        context: ThreadContext?
    ): WorkClassification
}
