package dev.foldcam.remote.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class SquareCropTest {
    @Test
    fun coverScreenIsCroppedToACentredSquare() {
        assertEquals(CropRect(0, 684, 1116), squareCrop(1116, 2484))
    }

    @Test
    fun innerScreenIsCroppedToACentredSquare() {
        assertEquals(CropRect(0, 86, 2268), squareCrop(2268, 2440))
    }

    @Test
    fun fractionShrinksTheSquare() {
        assertEquals(CropRect(250, 750, 500), squareCrop(1000, 2000, fraction = 0.5f))
    }

    @Test
    fun cropStaysInsideTheScreen() {
        assertEquals(0, squareCrop(1000, 2000, centerY = 0f).top)
        assertEquals(1000, squareCrop(1000, 2000, centerY = 1f).top)
    }
}
