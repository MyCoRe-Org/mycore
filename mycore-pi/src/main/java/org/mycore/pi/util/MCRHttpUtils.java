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

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.utils.DateUtils;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.mycore.common.MCRException;
import org.mycore.common.content.MCRContent;
import org.mycore.common.content.MCRStreamContent;

public class MCRHttpUtils {
    public static HttpClientBuilder getHttpClient() {
        int timeout = 5;

        return HttpClientBuilder.create()
            .setUserAgent(org.mycore.services.http.MCRHttpUtils.getHttpUserAgent())
            .setDefaultRequestConfig(
                RequestConfig.custom()
                    .setConnectionRequestTimeout(timeout, TimeUnit.SECONDS)
                    .build())
            .setConnectionManager(
                PoolingHttpClientConnectionManagerBuilder.create()
                    .setDefaultConnectionConfig(
                        ConnectionConfig.custom()
                            .setConnectTimeout(timeout, TimeUnit.SECONDS)
                            .setSocketTimeout(timeout, TimeUnit.SECONDS)
                            .build())
                    .setTlsSocketStrategy(DefaultClientTlsStrategy.createSystemDefault())
                    .build());
    }

    /**
     * Returns the time to wait given by the <code>Retry-After</code> header of a response, either as seconds or as
     * HTTP date.
     *
     * @param response the response
     * @return the time to wait, empty if the header is missing, invalid or in the past
     */
    public static Optional<Duration> getRetryAfter(HttpResponse response) {
        Header header = response.getFirstHeader(HttpHeaders.RETRY_AFTER);
        if (header == null || header.getValue() == null) {
            return Optional.empty();
        }
        String value = header.getValue().trim();
        if (value.matches("\\d+")) {
            try {
                return Optional.of(Duration.ofSeconds(Long.parseLong(value)));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        Instant date = DateUtils.parseStandardDate(value);
        if (date == null) {
            return Optional.empty();
        }
        Duration retryAfter = Duration.between(Instant.now(), date);
        return retryAfter.isNegative() ? Optional.empty() : Optional.of(retryAfter);
    }

    public static HttpClientResponseHandler<MCRContent> getMCRContentResponseHandler(URI requestURI) {
        return response -> {
            if (response.getCode() == HttpStatus.SC_OK) {
                return new MCRStreamContent(response.getEntity().getContent(), requestURI.toString()).getReusableCopy();
            } else {
                throw new MCRException("HTTP Response Code: " + response.getCode());
            }
        };
    }
}
