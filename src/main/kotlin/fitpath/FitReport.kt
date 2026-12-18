package fitpath

/** Compare the two guided carries using identical dimensions. All lengths are cm. */
data class FitReport(
    val flat: PivotRoute,
    val upright: PivotRoute,
    /** Signed space on each side at the centre of the door, before any turn. */
    val doorSideGap: Double
) {
    /** Prefer the flat route when both fit. No clearance is quoted for a blocked move. */
    val minimumGap: Double? get() = if (flat.fits) flat.minimumGap else upright.minimumGap

    /** Contact counts as blocked, so a flat sofa must be strictly shorter than this. */
    val maxFlatLength: Double? get() = flat.maxLength
}

fun fitReport(spec: PivotSpec): FitReport {
    fun route(upright: Boolean): PivotRoute {
        val carry = spec.copy(upright = upright)
        return when (spec.place) {
            Place.CORNER -> planCorner(carry)
            Place.ELEVATOR -> planElevator(carry)
        }
    }
    return FitReport(route(false), route(true), spec.doorSideGap)
}
