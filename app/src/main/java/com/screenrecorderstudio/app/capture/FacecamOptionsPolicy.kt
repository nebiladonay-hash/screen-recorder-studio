package com.screenrecorderstudio.app.capture

/** Supported facecam frame choices and safe preference normalization. */
object FacecamOptionsPolicy {
    const val CIRCLE = "circle"
    const val RECTANGLE = "rectangle"

    fun normalizeShape(value: String?): String =
        if (value == CIRCLE || value == RECTANGLE) value else CIRCLE

    fun nextEnabled(current: Boolean): Boolean = !current

    enum class ShapeSelectionAction { START, RECONFIGURE }

    fun actionForShapeSelection(facecamEnabled: Boolean): ShapeSelectionAction =
        if (facecamEnabled) ShapeSelectionAction.RECONFIGURE else ShapeSelectionAction.START
}
