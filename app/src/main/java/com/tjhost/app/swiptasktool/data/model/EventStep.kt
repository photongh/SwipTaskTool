package com.tjhost.app.swiptasktool.data.model

import java.util.UUID

enum class StepType {
    DELAY,
    TOAST,
    SNACKBAR,
    FORCE_STOP
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val type: StepType,
    val delayMs: Long = 1000L,
    val message: String = ""
) {
    companion object {
        fun createDefaultSequence(): List<ActionStep> {
            return listOf(
                ActionStep(type = StepType.DELAY, delayMs = 1000L),
                ActionStep(type = StepType.FORCE_STOP),
                ActionStep(type = StepType.TOAST, message = "")
            )
        }
    }
}
