/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.pi.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.apache.hc.client5.http.utils.DateUtils;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.message.BasicHttpResponse;
import org.junit.jupiter.api.Test;

public class MCRHttpUtilsTest {

    @Test
    public void testRetryAfterSeconds() {
        assertEquals(Optional.of(Duration.ofSeconds(120)), MCRHttpUtils.getRetryAfter(response("120")));
    }

    @Test
    public void testRetryAfterDate() {
        String date = DateUtils.formatStandardDate(Instant.now().plusSeconds(120));
        Duration retryAfter = MCRHttpUtils.getRetryAfter(response(date)).orElseThrow();
        assertTrue(retryAfter.compareTo(Duration.ofSeconds(110)) > 0, "Retry-After was " + retryAfter);
        assertTrue(retryAfter.compareTo(Duration.ofSeconds(120)) <= 0, "Retry-After was " + retryAfter);
    }

    @Test
    public void testRetryAfterDateInPast() {
        String date = DateUtils.formatStandardDate(Instant.now().minusSeconds(120));
        assertEquals(Optional.empty(), MCRHttpUtils.getRetryAfter(response(date)));
    }

    @Test
    public void testRetryAfterInvalid() {
        assertEquals(Optional.empty(), MCRHttpUtils.getRetryAfter(response("soon")));
    }

    @Test
    public void testRetryAfterMissing() {
        assertEquals(Optional.empty(),
            MCRHttpUtils.getRetryAfter(new BasicHttpResponse(HttpStatus.SC_TOO_MANY_REQUESTS)));
    }

    private static BasicHttpResponse response(String retryAfter) {
        BasicHttpResponse response = new BasicHttpResponse(HttpStatus.SC_TOO_MANY_REQUESTS);
        response.addHeader(HttpHeaders.RETRY_AFTER, retryAfter);
        return response;
    }
}
