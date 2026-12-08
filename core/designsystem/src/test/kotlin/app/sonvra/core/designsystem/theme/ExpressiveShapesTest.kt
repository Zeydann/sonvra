package app.sonvra.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveShapesTest {

    @Test
    fun `groupedItemShape picks single, top, middle, and bottom shapes`() {
        assertEquals(SonvraShapes.GroupSingle, groupedItemShape(0, 1))
        assertEquals(SonvraShapes.GroupTop, groupedItemShape(0, 3))
        assertEquals(SonvraShapes.GroupMiddle, groupedItemShape(1, 3))
        assertEquals(SonvraShapes.GroupBottom, groupedItemShape(2, 3))
    }
}
