package dev.mufasaxz.skydive

import dev.mufasaxz.skydive.ImagePrompt.Action.*
import org.junit.Assert.*
import org.junit.Test

class ImagePromptTest {
    @Test
    fun createsImagesWithoutTakingOverDrawingOrConversation() {
        for (s in
            listOf(
                "generate an image of a sunset",
                "create a picture of Blu",
                "make me a photorealistic portrait of a dog",
                "design a logo",
                "Can you generate a new wallpaper",
            )) assertTrue(s, ImagePrompt.create(s))
        for (s in
            listOf(
                "draw a whale",
                "draw a cat on the home screen",
                "send an image on whatsapp",
                "don't generate an image",
                "search for images",
                "open camera and take a picture",
            )) assertFalse(s, ImagePrompt.create(s))
    }

    @Test
    fun routesSelectedPhotoByTheRequestedAction() {
        for (s in
            listOf(
                "compare price",
                "find similar products and compare prices",
                "find this shirt",
                "where can I buy this",
                "how much is this",
                "find a similar blue shirt for less",
            )) assertEquals(s, COMPARE, ImagePrompt.attached(s))
        assertEquals("blue shirt", ImagePrompt.item("find a similar blue shirt for less"))
        assertEquals("shirt", ImagePrompt.item("circle to search the shirt in this image"))
        assertEquals("", ImagePrompt.item("compare prices"))
        assertEquals(ASK, ImagePrompt.attached("what kind of plant is this"))
        assertEquals(CIRCLE, ImagePrompt.attached("circle to search this jacket"))
        assertEquals(CREATE, ImagePrompt.attached("remove the background"))
        assertEquals(CREATE, ImagePrompt.attached("turn it into a drawing"))
        assertEquals(SHARE, ImagePrompt.attached("send this image to mum on WhatsApp"))
        for (s in
            listOf(
                "send this to Ali",
                "open telegram",
                "don't share this",
                "read my notifications",
                "cancel",
            )) assertEquals(s, IGNORE, ImagePrompt.attached(s))
    }
}
