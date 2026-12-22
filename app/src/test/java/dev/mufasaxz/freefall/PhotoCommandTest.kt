package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class PhotoCommandTest {
    private fun photo(text: String) = Capture.parse(Commands.request(text))

    @Test
    fun separatesCameraAndPictureMagnification() {
        assertEquals(
            Capture(zoom = 5, openAfter = true, viewZoom = 2),
            photo(
                "open the camera and zoom in to 5x then click a photo and open the picture and zoom to 2 x"
            ),
        )
        assertEquals(
            Capture(zoom = 2, openAfter = true),
            photo("take a photo at two times zoom and show me it"),
        )
        assertEquals(Capture(selfie = true, zoom = 2), photo("take a selfie at 2x"))
        assertEquals(Capture(zoom = 2, previewOnly = true), photo("open camera and zoom to 2x"))
        assertEquals(5, PhotoCommand.zoom("zomm in to 5 x"))
        assertEquals(1, PhotoCommand.open(Commands.request("open the picture")))
        assertEquals(
            2,
            PhotoCommand.open(Commands.request("show the last photo and zoom in to two times")),
        )
    }

    @Test
    fun noImplicitCaptureOrSharing() {
        assertNull(photo("zoom to 5x"))
        assertNull(photo("don't click a photo and open it"))
        assertNull(photo("click a picture at 5x and send to someone"))
        assertNull(photo("click a photo then post it"))
        assertNull(PhotoCommand.open("open the pictures and send them"))
        assertNull(PhotoCommand.zoom("zoom to 25x"))
    }
}
