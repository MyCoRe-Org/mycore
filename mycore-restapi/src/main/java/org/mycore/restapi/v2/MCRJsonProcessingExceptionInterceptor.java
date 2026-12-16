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

package org.mycore.restapi.v2;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;
import jakarta.ws.rs.ext.ReaderInterceptor;
import jakarta.ws.rs.ext.ReaderInterceptorContext;
import jakarta.ws.rs.ext.WriterInterceptor;
import jakarta.ws.rs.ext.WriterInterceptorContext;

/**
 * Maps Jackson exceptions to an {@link MCRErrorResponse}, independent of the exception mappers that other JSON
 * providers on the classpath may register: <code>400</code> if a request body cannot be read, <code>500</code> if a
 * response cannot be written or a type cannot be handled by Jackson at all.
 */
@Provider
public class MCRJsonProcessingExceptionInterceptor implements ReaderInterceptor, WriterInterceptor {

    @Override
    public Object aroundReadFrom(ReaderInterceptorContext context) throws IOException {
        try {
            return context.proceed();
        } catch (InvalidDefinitionException e) {
            throw toServerError(e);
        } catch (JsonProcessingException e) {
            throw MCRErrorResponse.fromStatus(Response.Status.BAD_REQUEST.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.INVALID_REQUEST_BODY)
                .withMessage(getMessage(e))
                .withCause(e)
                .toException();
        }
    }

    @Override
    public void aroundWriteTo(WriterInterceptorContext context) throws IOException {
        try {
            context.proceed();
        } catch (JsonProcessingException e) {
            throw toServerError(e);
        }
    }

    private static WebApplicationException toServerError(JsonProcessingException e) {
        return new WebApplicationException(e, MCRExceptionMapper.fromException(e));
    }

    private static String getMessage(JsonProcessingException e) {
        if (!(e instanceof JsonMappingException mappingException)) {
            return "request body is not valid JSON";
        }
        if (mappingException.getPath().isEmpty()) {
            return "request body does not match the expected structure";
        }
        String pointer = toPointer(mappingException.getPath());
        if (mappingException instanceof UnrecognizedPropertyException) {
            return "request body contains unknown property " + pointer;
        }
        return "request body has an invalid value at " + pointer;
    }

    private static String toPointer(List<JsonMappingException.Reference> path) {
        return path.stream()
            .map(reference -> reference.getFieldName() != null
                ? reference.getFieldName().replace("~", "~0").replace("/", "~1")
                : String.valueOf(reference.getIndex()))
            .collect(Collectors.joining("/", "/", ""));
    }
}
