package com.example.simulation

data class PlayerInput(
    val seq: Int = 0,
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val aimX: Float = 0f,
    val aimY: Float = 0f,
    val isFiring: Boolean = false,
    val boostPressed: Boolean = false,
    val abilityPressed: Boolean = false,
    val autoAim: Boolean = false,
    val timestampMs: Long = 0L
) {
    fun sanitized(): PlayerInput {
        val mx = if (moveX.isFinite()) moveX.coerceIn(-1f, 1f) else 0f
        val my = if (moveY.isFinite()) moveY.coerceIn(-1f, 1f) else 0f
        val ax = if (aimX.isFinite()) aimX.coerceIn(-1f, 1f) else 0f
        val ay = if (aimY.isFinite()) aimY.coerceIn(-1f, 1f) else 0f
        return copy(moveX = mx, moveY = my, aimX = ax, aimY = ay)
    }
}
