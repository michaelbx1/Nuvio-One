package com.nuvio.tv.domain.model

import com.nuvio.tv.data.remote.dto.mdblist.MDBListMediaResponseDto
import com.nuvio.tv.data.remote.dto.mdblist.MDBListMediaRatingDto
import org.junit.Test
import org.junit.Assert.*

class MetacriticUserRatingTest {
    @Test fun scoresAreSeparateAndValidated() {
        val ratings = MDBListMediaResponseDto(ratings = listOf(
            MDBListMediaRatingDto("metacritic", 84.0),
            MDBListMediaRatingDto("metacriticuser", 11.0),
            MDBListMediaRatingDto("metacriticuser", 8.7)
        )).toRatings()
        assertEquals(84.0, ratings.metacritic!!, 0.0)
        assertEquals(8.7, ratings.metacriticUser!!, 0.0)
        assertFalse(MDBListRatings(metacriticUser = 8.7).isEmpty())
        assertFalse(MDBListSettings().enabledRatingOrder().contains("metacriticuser"))
        assertTrue(MDBListSettings(showMetacriticUser = true).enabledRatingOrder().contains("metacriticuser"))
    }
}
