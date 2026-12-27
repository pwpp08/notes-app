package io.github.pwpp08.notes

import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Room
import io.github.pwpp08.notes.ui.sharing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomTest {
    @Test fun aPhoneIsAPhoneEitherWayUp() {
        assertTrue(Room.of(405.dp, 880.dp, 0.dp).run { phone && upright })
        assertTrue(Room.of(880.dp, 405.dp, 32.dp).run { phone && !upright && width == 848.dp })
        assertFalse(Room.of(1280.dp, 800.dp, 0.dp).phone)
        assertFalse(Room.of(800.dp, 1280.dp, 0.dp).phone)
    }

    @Test fun cardsShareTheWidth() {
        for (width in 300..900) for (least in listOf(150, 280)) {
            val card = sharing(width.dp, least.dp).value
            val count = ((width + 12) / (card + 12)).toInt()
            assertTrue("$count cards of $card in $width", card * count + 12 * (count - 1) < width)
            assertTrue(card >= minOf(least, width) - 2)
        }
        assertEquals(180.dp, sharing(373.dp, 150.dp))
    }

    @Test fun compactAndWideTablets() {
        assertTrue(Room.of(720.dp, 1100.dp, 0.dp).run { !phone && compact && !wide })
        assertTrue(Room.of(800.dp, 620.dp, 0.dp).run { !phone && compact && !wide })
        assertTrue(Room.of(960.dp, 720.dp, 0.dp).run { !phone && !compact && !wide })
        assertTrue(Room.of(1280.dp, 800.dp, 0.dp).run { !phone && !compact && wide })
        assertFalse(Room.of(800.dp, 405.dp, 0.dp).run { compact || wide })
    }
}
