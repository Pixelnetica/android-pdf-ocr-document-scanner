package com.pixelnetica.easyscan.data

import com.pixelnetica.easyscan.PaperProperties
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Host-side checks for the two repository contracts that need no device: the
 * scope the repository launches its work in, and the mappings between the
 * app's paper enums and the ones the SDK and the settings store use.
 */
class PaperAndScopeTest {

    /**
     * Every launch in the repository has to share one supervisor, which means
     * the scope's context is a value and not something rebuilt per read.
     */
    @Test
    fun repositoryScopeKeepsOneJobForItsLifetime() {
        val scope = RepositoryScope(CoroutineExceptionHandler { _, _ -> })

        val first = scope.coroutineContext[Job]
        val second = scope.coroutineContext[Job]

        assertNotNull("the scope must carry a job", first)
        assertSame("both reads must see the same job", first, second)
    }

    /**
     * The app's paper sizes and the SDK's are two separate enums that happen
     * to use the same names, so the mapping is checked by name. Matching them
     * by declaration order would pass this check today and write pages onto
     * the wrong paper the moment either list gains an entry in the middle.
     */
    @Test
    fun paperSizesMapToTheSdkSizeOfTheSameName() {
        Page.Paper.Predefined.Size.entries.forEach { size ->
            assertEquals(size.name, size.toImageWriterSize().name)
        }
    }

    @Test
    fun paperOrientationsMapToTheSdkOrientationOfTheSameName() {
        Page.Paper.Orientation.entries.forEach { orientation ->
            assertEquals(orientation.name, orientation.toImageWriterOrientation().name)
        }
    }

    @Test
    fun storedOrientationsRoundTripThroughTheSettingsEnum() {
        Page.Paper.Orientation.entries.forEach { orientation ->
            val stored = orientation.toStoredOrientation()
            assertEquals(orientation.name.uppercase(), stored.name)
            assertEquals(orientation, stored.toPageOrientation())
        }
    }

    /**
     * A settings file written by a later build can name an orientation this
     * build has no case for; reading it must give the default rather than
     * throw.
     */
    @Test
    fun anUnknownStoredOrientationReadsAsTheDefault() {
        assertEquals(
            Page.Paper.Orientation.Auto,
            PaperProperties.Orientation.UNRECOGNIZED.toPageOrientation(),
        )
    }
}
