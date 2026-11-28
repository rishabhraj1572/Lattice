package app.lattice.data

/** Versioned locally: changing a disclosure can require acknowledgement again.
 * These suppress repeat education, never platform permissions or send validation. */
internal object WarningAcknowledgements {
    const val attachments = "disclosure.attachments.v1"
    const val dictation = "disclosure.dictation.v1"
}
