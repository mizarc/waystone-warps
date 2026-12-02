package dev.mizarc.waystonewarps.application.services

/** How the cost of extra waystones grows as a player owns more of them. */
enum class ExtraCostScaleMode {
    /** The increase is added to the cost each step. */
    ADDITIVE,

    /** The cost is multiplied by the increase each step. Rounded up when charged. */
    MULTIPLICATIVE,

    /** The same as [MULTIPLICATIVE], but rounded to the nearest whole number when charged. */
    ROUNDED
}
