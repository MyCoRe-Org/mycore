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

import static org.mycore.restapi.v2.MCRRestAuthorizationFilter.PARAM_DERID;
import static org.mycore.restapi.v2.MCRRestAuthorizationFilter.PARAM_DER_PATH;
import static org.mycore.restapi.v2.MCRRestAuthorizationFilter.PARAM_MCRID;
import static org.mycore.restapi.v2.MCRRestStatusCode.BAD_REQUEST;
import static org.mycore.restapi.v2.MCRRestStatusCode.CREATED;
import static org.mycore.restapi.v2.MCRRestStatusCode.NO_CONTENT;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.apache.commons.compress.archivers.ArchiveOutputStream;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.commons.io.output.CountingOutputStream;
import org.apache.commons.io.output.DeferredFileOutputStream;
import org.apache.logging.log4j.LogManager;
import org.mycore.common.MCRSessionMgr;
import org.mycore.common.MCRTransactionManager;
import org.mycore.common.config.MCRConfiguration2;
import org.mycore.common.content.MCRPathContent;
import org.mycore.common.content.util.MCRRestContentHelper;
import org.mycore.common.digest.MCRDigest;
import org.mycore.common.digest.MCRMD5Digest;
import org.mycore.common.digest.MCRSHA512Digest;
import org.mycore.datamodel.metadata.MCRObjectID;
import org.mycore.datamodel.niofs.MCRDigestAttributeView;
import org.mycore.datamodel.niofs.MCRFileAttributes;
import org.mycore.datamodel.niofs.MCRPath;
import org.mycore.datamodel.niofs.archive.MCRArchiver;
import org.mycore.datamodel.niofs.archive.MCRTarArchiver;
import org.mycore.datamodel.niofs.archive.MCRZipArchiver;
import org.mycore.datamodel.niofs.utils.MCRRecursiveDeleter;
import org.mycore.frontend.jersey.MCRCacheControl;
import org.mycore.restapi.annotations.MCRRequireTransaction;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.google.common.collect.Ordering;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.ServletContext;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.core.Variant;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

@Path("/objects/{" + PARAM_MCRID + "}/derivates/{" + PARAM_DERID + "}/contents{" + PARAM_DER_PATH + ":(/[^/]+)*}")
public class MCRRestDerivateContents {
    private static final String HTTP_HEADER_IS_DIRECTORY = "X-MCR-IsDirectory";

    private static final List<MCRArchiver<?>> ARCHIVERS = List.of(new MCRZipArchiver(), new MCRTarArchiver());

    private static final Map<MediaType, MCRArchiver<?>> ARCHIVERS_BY_MEDIA_TYPE = ARCHIVERS.stream()
        .collect(Collectors.toMap(archiver -> MediaType.valueOf(archiver.getMimeType()), Function.identity()));

    private static final List<Variant> DIRECTORY_VARIANTS = Variant.mediaTypes(Stream.concat(
        Stream.of(MediaType.APPLICATION_XML_TYPE, MediaType.APPLICATION_JSON_TYPE),
        ARCHIVERS.stream().map(archiver -> MediaType.valueOf(archiver.getMimeType())))
        .toArray(MediaType[]::new)).build();

    @Context
    ContainerRequestContext request;

    @Context
    ServletContext context;

    @Parameter(example = "mir_mods_00004711")
    @PathParam(PARAM_MCRID)
    MCRObjectID mcrId;

    @Parameter(example = "mir_derivate_00004711")
    @PathParam(PARAM_DERID)
    MCRObjectID derid;

    @PathParam(PARAM_DER_PATH)
    @DefaultValue("")
    String path;

    private static Response createDirectory(MCRPath mcrPath) {
        try {
            BasicFileAttributes directoryAttrs = Files.readAttributes(mcrPath, BasicFileAttributes.class);
            if (!directoryAttrs.isDirectory()) {
                throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                    .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_CREATE_DIRECTORY_ON_FILE)
                    .withMessage("Could not create directory " + mcrPath + ". A file allready exist!")
                    .toException();
            }
            return Response.noContent().build();
        } catch (IOException e) {
            //does not exist
            LogManager.getLogger().info("Creating directory: {}", mcrPath);
            try {
                doWithinTransaction(() -> {
                    createParentDirectories(mcrPath);
                    Files.createDirectory(mcrPath);
                });
            } catch (IOException e2) {
                e2.addSuppressed(e);
                throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                    .withCause(e2)
                    .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_CREATE_DIRECTORY)
                    .withMessage("Could not create directory " + mcrPath + ".")
                    .withDetail(e.getMessage())
                    .withCause(e)
                    .toException();
            }
            return Response.status(Response.Status.CREATED).build();
        }
    }

    /**
     * Runs the operation in its own transaction and rolls it back if the operation fails.
     * <p>
     * The PUT endpoint is deliberately not annotated with {@link MCRRequireTransaction}: the request itself runs
     * without a transaction, so no transaction (and no database connection) is held while a client uploads. Only the
     * short write of the completely received content runs in a transaction, see
     * {@link #writeFile(InputStream, MCRPath, boolean)}.
     */
    private static void doWithinTransaction(IOOperation op) throws IOException {
        MCRSessionMgr.getCurrentSession();
        MCRTransactionManager.beginTransactions();
        try {
            op.run();
        } catch (IOException | RuntimeException | Error e) {
            try {
                MCRTransactionManager.rollbackTransactions();
            } catch (RuntimeException rollbackException) {
                e.addSuppressed(rollbackException);
            }
            throw e;
        }
        // commitTransactions() would also roll back, but throws an unchecked MCRTransactionException; an
        // IOException is mapped to the error code of the operation by the callers
        if (MCRTransactionManager.hasRollbackOnlyTransactions()) {
            MCRTransactionManager.rollbackTransactions();
            throw new IOException("Transaction was marked rollback-only and has been rolled back.");
        }
        MCRTransactionManager.commitTransactions();
    }

    /**
     * Checks before the request body is received that the nearest existing ancestor of the given path is a
     * directory, so that an upload below a file is rejected at once. Reading needs no transaction. The parent
     * directories are created later within the transaction, see {@link #createParentDirectories(MCRPath)}.
     */
    private static void checkParentDirectories(MCRPath mcrPath) {
        for (MCRPath ancestor = mcrPath.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            if (Files.exists(ancestor)) {
                if (!Files.isDirectory(ancestor)) {
                    throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                        .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_NOT_DIRECTORY)
                        .withMessage("A file " + ancestor + " exists and can not be used as parent directory.")
                        .toException();
                }
                return;
            }
        }
    }

    /**
     * Creates the missing parent directories of the given path. Called within a transaction.
     */
    private static void createParentDirectories(MCRPath mcrPath) {
        if (mcrPath.getNameCount() <= 1) {
            return;
        }
        MCRPath parentDirectory = mcrPath.getParent();
        try {
            Files.createDirectories(parentDirectory);
        } catch (FileAlreadyExistsException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_NOT_DIRECTORY)
                .withMessage("A file " + parentDirectory + " exists and can not be used as parent directory.")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.NOT_FOUND.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_NOT_FOUND)
                .withMessage("Could not find directory " + parentDirectory + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
    }

    /**
     * Writes the request body to the given path.
     * <p>
     * The body is received completely first, in memory or in a temporary file, without a transaction. Then the
     * missing parent directories and the file are written in one transaction, which is rolled back if writing fails.
     *
     * @param contents the request body
     * @param mcrPath the path of the file
     * @param createNew {@code true} to create a new file, {@code false} to replace an existing one
     */
    private static void writeFile(InputStream contents, MCRPath mcrPath, boolean createNew) throws IOException {
        int memBuf = getUploadMemThreshold();
        java.io.File uploadDirectory = getUploadTempStorage();
        DeferredFileOutputStream dfos = DeferredFileOutputStream.builder()
            .setThreshold(memBuf)
            .setPrefix(mcrPath.getOwner())
            // not the file name: prefix, random part and a long file name could exceed the file name limit
            .setSuffix(".upload")
            .setDirectory(uploadDirectory).get();
        try {
            try (MaxBytesOutputStream mbos = new MaxBytesOutputStream(dfos)) {
                contents.transferTo(mbos);
            }
            doWithinTransaction(() -> {
                createParentDirectories(mcrPath);
                OutputStream out = createNew
                    ? Files.newOutputStream(mcrPath, StandardOpenOption.CREATE_NEW)
                    : Files.newOutputStream(mcrPath);
                try (out) {
                    if (dfos.isInMemory()) {
                        out.write(dfos.getData());
                    } else {
                        Files.copy(dfos.getFile().toPath(), out);
                    }
                } catch (IOException e) {
                    if (createNew) {
                        // the rollback does not remove the file on non-transactional file systems
                        deleteIncompleteFile(mcrPath, e);
                    }
                    throw e;
                }
            });
        } finally {
            java.io.File tempFile = dfos.getFile();
            if (tempFile != null && tempFile.exists()) {
                LogManager.getLogger().debug("Deleting file {} of size {}.", tempFile::getAbsolutePath,
                    tempFile::length);
                Files.deleteIfExists(tempFile.toPath());
            }
        }
    }

    private static void deleteIncompleteFile(MCRPath mcrPath, IOException cause) {
        try {
            Files.deleteIfExists(mcrPath);
        } catch (IOException e) {
            cause.addSuppressed(e);
            LogManager.getLogger().warn("Error while deleting incomplete file.", e);
        }
    }

    private static Response updateFile(InputStream contents, MCRPath mcrPath) {
        LogManager.getLogger().info("Updating file: {}", mcrPath);
        try {
            writeFile(contents, mcrPath, false);
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_UPDATE_FILE)
                .withMessage("Could not update file " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        return Response.noContent().build();
    }

    private static Response createFile(InputStream contents, MCRPath mcrPath) {
        LogManager.getLogger().info("Creating file: {}", mcrPath);
        try {
            writeFile(contents, mcrPath, true);
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_CREATE_DIRECTORY)
                .withMessage("Could not create file " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        return Response.status(Response.Status.CREATED).build();
    }

    private static EntityTag getETag(MCRPath path, MCRFileAttributes attrs) {
        MCRPathContent content = new MCRPathContent(path, attrs);
        String eTag;
        try {
            eTag = content.getETag();
        } catch (IOException ignored) {
            return null;
        }
        return MCRRestContentHelper.parseEtag(eTag);
    }

    private static long getUploadMaxSize() {
        return MCRConfiguration2.getOrThrow("MCR.FileUpload.MaxSize", Long::parseLong);
    }

    private static java.io.File getUploadTempStorage() {
        return MCRConfiguration2.getOrThrow("MCR.FileUpload.TempStoragePath", java.io.File::new);
    }

    private static int getUploadMemThreshold() {
        return MCRConfiguration2.getOrThrow("MCR.FileUpload.MemoryThreshold", Integer::parseInt);
    }

    /**
     * Generate Digest header value.
     * @see <a href="https://tools.ietf.org/html/rfc3230">RFC 3230</a>
     * @see <a href="https://tools.ietf.org/html/rfc5843">RFC 45843</a>
     */
    private static String getReprDigestHeaderValue(MCRDigest digest) {
        final String algorithm = digest.getAlgorithm().toLowerCase();
        final String encodedValue = Base64.getEncoder().encodeToString(digest.toBytes());
        return algorithm + "=:" + encodedValue + ":";
    }

    @HEAD
    @MCRCacheControl(sMaxAge = @MCRCacheControl.Age(time = 1, unit = TimeUnit.DAYS))
    @Operation(description = "get information about mime-type(s), last modified, ETag (md5sum) and ranges support",
        tags = MCRRestUtils.TAG_MYCORE_FILE,
        responses = @ApiResponse(
            description = "Use this for single file metadata queries only. Support is implemented for user agents.",
            headers = {
                @Header(name = "Content-Type", description = "mime type of file"),
                @Header(name = "Content-Length", description = "size of file"),
                @Header(name = "ETag", description = "MD5 sum of file"),
                @Header(name = "Last-Modified", description = "last modified date of file"),
            }))
    public Response getFileOrDirectoryMetadata() {
        MCRRestDerivates.validateDerivateRelation(mcrId, derid);
        MCRPath mcrPath = getPath();
        MCRFileAttributes fileAttributes;
        try {
            fileAttributes = Files.readAttributes(mcrPath, MCRFileAttributes.class);
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.NOT_FOUND.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_NOT_FOUND)
                .withMessage("Could not find file or directory " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        if (fileAttributes.isDirectory()) {
            return Response.ok()
                .variants(Variant
                    .mediaTypes(MediaType.APPLICATION_JSON_TYPE, MediaType.APPLICATION_XML_TYPE)
                    .build())
                .build();
        }
        String mimeType = context.getMimeType(path);
        return Response
            .status(Response.Status.PARTIAL_CONTENT)
            .header("Accept-Ranges", "bytes")
            .header(HttpHeaders.CONTENT_TYPE, mimeType)
            .lastModified(Date.from(fileAttributes.lastModifiedTime().toInstant()))
            .header(HttpHeaders.CONTENT_LENGTH, fileAttributes.size())
            .tag(getETag(mcrPath, fileAttributes))
            .header("Repr-Digest", getReprDigestHeaderValue(fileAttributes.digest()))
            .build();
    }

    @GET
    @Produces({ MediaType.APPLICATION_XML, MediaType.APPLICATION_JSON + ";charset=UTF-8",
        MCRZipArchiver.MIME_TYPE, MCRTarArchiver.MIME_TYPE, MediaType.WILDCARD })
    @MCRCacheControl(maxAge = @MCRCacheControl.Age(time = 1, unit = TimeUnit.DAYS),
        sMaxAge = @MCRCacheControl.Age(time = 1, unit = TimeUnit.DAYS))
    @Operation(
        summary = "List directory contents or serves file given by {path} in derivate",
        description = "If {path} is a directory, the response depends on the Accept header: application/xml or "
            + "application/json list the directory, application/zip or application/x-tar deliver all files of "
            + "the directory as archive. For the whole derivate the archive formats can also be requested with "
            + "the file extensions 'contents.zip' and 'contents.tar'.",
        tags = MCRRestUtils.TAG_MYCORE_FILE)
    public Response getFileOrDirectory(@Context UriInfo uriInfo, @Context HttpHeaders requestHeader) {
        MCRRestDerivates.validateDerivateRelation(mcrId, derid);
        LogManager.getLogger().info("{}:{}", derid, path);
        MCRPath mcrPath = MCRPath.getPath(derid.toString(), path);
        MCRFileAttributes fileAttributes;
        try {
            fileAttributes = Files.readAttributes(mcrPath, MCRFileAttributes.class);
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.NOT_FOUND.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_NOT_FOUND)
                .withMessage("Could not find file or directory " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        Date lastModified = new Date(fileAttributes.lastModifiedTime().toMillis());
        if (fileAttributes.isDirectory()) {
            Variant variant = request.getRequest().selectVariant(DIRECTORY_VARIANTS);
            MCRArchiver<?> archiver = variant == null ? null : ARCHIVERS_BY_MEDIA_TYPE.get(variant.getMediaType());
            if (archiver != null) {
                return serveArchive(mcrPath, archiver);
            }
            return MCRRestUtils
                .getCachedResponse(request.getRequest(), lastModified)
                .orElseGet(() -> serveDirectory(mcrPath, fileAttributes));
        }
        return MCRRestUtils
            .getCachedResponse(request.getRequest(), lastModified, getETag(mcrPath, fileAttributes))
            .orElseGet(() -> {
                MCRPathContent content = new MCRPathContent(mcrPath, fileAttributes);
                content.setMimeType(context.getMimeType(mcrPath.getFileName().toString()));
                try {
                    final List<Map.Entry<String, String>> responseHeader = List
                        .of(Map.entry("Repr-Digest", getReprDigestHeaderValue(fileAttributes.digest())));
                    return MCRRestContentHelper.serveContent(content, uriInfo, requestHeader, responseHeader);
                } catch (IOException e) {
                    throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                        .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_IO_ERROR)
                        .withMessage("Could not send file " + mcrPath + ".")
                        .withDetail(e.getMessage())
                        .withCause(e)
                        .toException();
                }
            });
    }

    @PUT
    @Consumes(MediaType.WILDCARD)
    @Operation(summary = "Creates directory or file. Parent directories will be created if they do not exist.",
        parameters = {
            @Parameter(in = ParameterIn.HEADER,
                name = HTTP_HEADER_IS_DIRECTORY,
                description = "set to 'true' if a new directory should be created",
                schema = @Schema(type = "boolean")) },
        responses = {
            @ApiResponse(responseCode = NO_CONTENT, description = "if directory already exists or while was updated"),
            @ApiResponse(responseCode = CREATED, description = "if directory or file was created"),
            @ApiResponse(responseCode = BAD_REQUEST,
                description = "if directory overwrites file or vice versa; content length is too big"),
        },
        tags = MCRRestUtils.TAG_MYCORE_FILE)
    public Response createFileOrDirectory(InputStream contents) {
        MCRRestDerivates.validateDerivateRelation(mcrId, derid);
        MCRPath mcrPath = MCRPath.getPath(derid.toString(), path);
        // missing parent directories are created in the same transaction as the file or directory
        if (isFile()) {
            long maxSize = getUploadMaxSize();
            String contentLength = request.getHeaderString(HttpHeaders.CONTENT_LENGTH);
            if (contentLength != null && Long.parseLong(contentLength) > maxSize) {
                throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                    .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_SIZE)
                    .withMessage("Maximum file size (" + maxSize + " bytes) exceeded.")
                    .withDetail(contentLength)
                    .toException();
            }
            checkParentDirectories(mcrPath);
            return updateOrCreateFile(contents, mcrPath);
        } else {
            //is directory
            return createDirectory(mcrPath);
        }
    }

    @DELETE
    @Operation(summary = "Deletes file or directory.",
        responses = { @ApiResponse(responseCode = NO_CONTENT, description = "if deletion was successful")
        },
        tags = MCRRestUtils.TAG_MYCORE_FILE)
    @MCRRequireTransaction
    public Response deleteFileOrDirectory() {
        MCRRestDerivates.validateDerivateRelation(mcrId, derid);
        MCRPath mcrPath = getPath();
        try {
            if (Files.exists(mcrPath) && Files.isDirectory(mcrPath)) {
                //delete (sub-)directory and all its containing files and dirs
                Files.walkFileTree(mcrPath, new MCRRecursiveDeleter());
                return Response.noContent().build();
            } else if (Files.deleteIfExists(mcrPath)) {
                return Response.noContent().build();
            }
        } catch (DirectoryNotEmptyException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_DIRECTORY_NOT_EMPTY)
                .withMessage("Directory " + mcrPath + " is not empty.")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_DELETE)
                .withMessage("Could not delete file or directory " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        throw MCRErrorResponse.ofStatusCode(Response.Status.NOT_FOUND.getStatusCode())
            .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_NOT_FOUND)
            .withMessage("Could not find file or directory " + mcrPath + ".")
            .toException();
    }

    private Response updateOrCreateFile(InputStream contents, MCRPath mcrPath) {
        MCRFileAttributes fileAttributes;
        try {
            fileAttributes = Files.readAttributes(mcrPath, MCRFileAttributes.class);
            if (!fileAttributes.isRegularFile()) {
                throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                    .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_NOT_FILE)
                    .withMessage(mcrPath + " is not a file.")
                    .toException();
            }
        } catch (IOException e) {
            //does not exist
            return createFile(contents, mcrPath);
        }
        //file does already exist
        Date lastModified = new Date(fileAttributes.lastModifiedTime().toMillis());
        EntityTag eTag = getETag(mcrPath, fileAttributes);
        Optional<Response> cachedResponse = MCRRestUtils.getCachedResponse(request.getRequest(), lastModified,
            eTag);
        return cachedResponse.orElseGet(() -> updateFile(contents, mcrPath));
    }

    private boolean isFile() {
        //as per https://tools.ietf.org/html/rfc7230#section-3.3
        MultivaluedMap<String, String> headers = request.getHeaders();
        return ((!"true".equalsIgnoreCase(headers.getFirst(HTTP_HEADER_IS_DIRECTORY))))
            && !request.getUriInfo().getPath().endsWith("/")
            && (headers.containsKey(HttpHeaders.CONTENT_LENGTH) || headers.containsKey("Transfer-Encoding"));
    }

    private <T extends ArchiveOutputStream<?>> Response serveArchive(MCRPath dir, MCRArchiver<T> archiver) {
        // the archive is generated on the fly, so the tree is walked once to get a validator for caches
        Date lastModified;
        try {
            lastModified = new Date(archiver.getLastModified(dir));
        } catch (IOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_IO_ERROR)
                .withMessage("Could not read " + dir + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        Optional<Response> cachedResponse = MCRRestUtils.getCachedResponse(request.getRequest(), lastModified);
        if (cachedResponse.isPresent()) {
            return cachedResponse.get();
        }
        String comment = "Created by " + request.getUriInfo().getRequestUri() + " at " + Instant.now();
        StreamingOutput stream = out -> {
            // the shield keeps the entity stream open, closing it would end the MCRSession too early
            T container = archiver.createContainer(CloseShieldOutputStream.wrap(out), comment);
            // on errors the archive is neither finished nor closed, so the client receives a broken download
            // instead of a valid but incomplete archive
            archiver.sendTree(dir, container);
            container.finish();
            container.close();
        };
        String fileName = path.isEmpty() ? derid.toString() : derid + path.replace('/', '-');
        return Response.ok(stream, archiver.getMimeType())
            .lastModified(lastModified)
            .header(HttpHeaders.CONTENT_DISPOSITION,
                MCRRestUtils.getContentDisposition("attachment", fileName + "." + archiver.getFileExtension()))
            .build();
    }

    private Response serveDirectory(MCRPath mcrPath, MCRFileAttributes dirAttrs) {
        Directory dir = new Directory(mcrPath, dirAttrs);
        try (DirectoryStream ds = Files.newDirectoryStream(mcrPath)) {
            //A SecureDirectoryStream may get attributes faster than reading attributes for every path instance
            Function<MCRPath, MCRFileAttributes> attrResolver = p -> {
                try {
                    return (ds instanceof SecureDirectoryStream)
                        ? ((SecureDirectoryStream<MCRPath>) ds).getFileAttributeView(MCRPath.ofPath(p.getFileName()),
                            MCRDigestAttributeView.class).readAllAttributes() //usually faster
                        : Files.readAttributes(p, MCRFileAttributes.class);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            };
            List<DirectoryEntry> entries = StreamSupport
                .stream(((DirectoryStream<MCRPath>) ds).spliterator(), false)
                .collect(Collectors.toMap(p -> p, attrResolver))
                .entrySet()
                .stream()
                .map(e -> e.getValue().isDirectory() ? new Directory(e.getKey(), e.getValue())
                    : new File(e.getKey(), e.getValue(), context.getMimeType(e.getKey().getFileName().toString())))
                .sorted() //directories first, than sort for filename
                .collect(Collectors.toList());
            dir.setEntries(entries);
        } catch (IOException | UncheckedIOException e) {
            throw MCRErrorResponse.ofStatusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_IO_ERROR)
                .withMessage("Could not send directory " + mcrPath + ".")
                .withDetail(e.getMessage())
                .withCause(e)
                .toException();
        }
        return Response.ok(dir).lastModified(new Date(dirAttrs.lastModifiedTime().toMillis())).build();
    }

    private MCRPath getPath() {
        return MCRPath.getPath(derid.toString(), path);
    }

    @FunctionalInterface
    private interface IOOperation {
        void run() throws IOException;
    }

    @XmlRootElement(name = "directory")
    @XmlAccessorType(XmlAccessType.PROPERTY)
    @JsonAutoDetect(getterVisibility = JsonAutoDetect.Visibility.PUBLIC_ONLY)
    @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
    private static class Directory extends DirectoryEntry {
        private List<Directory> dirs;

        private List<File> files;

        Directory() {
            super();
        }

        Directory(MCRPath p, MCRFileAttributes attr) {
            super(p, attr);
        }

        void setEntries(List<? extends DirectoryEntry> entries) {
            LogManager.getLogger().info(entries);
            dirs = new ArrayList<>();
            files = new ArrayList<>();
            entries.stream()
                .collect(Collectors.groupingBy(Object::getClass))
                .forEach((c, e) -> {
                    if (File.class.isAssignableFrom(c)) {
                        files.addAll((List<File>) e);
                    } else if (Directory.class.isAssignableFrom(c)) {
                        dirs.addAll((List<Directory>) e);
                    }

                });
        }

        @XmlElement(name = "directory")
        @JsonProperty("directories")
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        public List<Directory> getDirs() {
            return dirs;
        }

        @XmlElement(name = "file")
        @JsonProperty("files")
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        public List<File> getFiles() {
            return files;
        }

    }

    private static class File extends DirectoryEntry {

        private String mimeType;

        private MCRDigest digest;

        private long size;

        File() {
            super();
        }

        File(MCRPath p, MCRFileAttributes attr, String mimeType) {
            super(p, attr);
            this.digest = attr.digest();
            this.size = attr.size();
            this.mimeType = mimeType;
        }

        @XmlAttribute
        @JsonProperty(index = 1)
        public long getSize() {
            return size;
        }

        @XmlAttribute(name = MCRSHA512Digest.ALGORITHM_NAME_NORMALIZED)
        @JsonProperty(index = 2)
        public String getSha512() {
            return (digest instanceof MCRSHA512Digest) ? digest.toHexString() : null;
        }

        @XmlAttribute(name = MCRMD5Digest.ALGORITHM_NAME_NORMALIZED)
        @JsonProperty(index = 3)
        public String getMd5() {
            return (digest instanceof MCRMD5Digest) ? digest.toHexString() : null;
        }

        @XmlAttribute
        @JsonProperty(index = 4)
        public String getMimeType() {
            return mimeType;
        }
    }

    @JsonInclude(content = JsonInclude.Include.NON_NULL)
    private abstract static class DirectoryEntry implements Comparable<DirectoryEntry> {
        private String name;

        private Date modified;

        DirectoryEntry(MCRPath p, MCRFileAttributes attr) {
            this.name = Optional.ofNullable(p.getFileName())
                .map(java.nio.file.Path::toString)
                .orElse(null);
            this.modified = Date.from(attr.lastModifiedTime().toInstant());
        }

        DirectoryEntry() {
        }

        @XmlAttribute
        @JsonProperty(index = 0)
        @JsonInclude(content = JsonInclude.Include.NON_EMPTY)
        String getName() {
            return name;
        }

        @XmlAttribute
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = MCRRestUtils.JSON_DATE_FORMAT)
        @JsonProperty(index = 2)
        public Date getModified() {
            return modified;
        }

        @Override
        public int compareTo(DirectoryEntry o) {
            return Ordering
                .<DirectoryEntry>from((de1, de2) -> {
                    if (de1 instanceof Directory && !(de2 instanceof Directory)) {
                        return -1;
                    }
                    if (de1.getClass().equals(de2.getClass())) {
                        return 0;
                    }
                    return 1;
                })
                .compound(Comparator.comparing(DirectoryEntry::getName))
                .compare(this, o);
        }
    }

    private static class MaxBytesOutputStream extends CountingOutputStream {

        private final long maxSize;

        MaxBytesOutputStream(OutputStream out) {
            super(out);
            maxSize = getUploadMaxSize();
        }

        @Override
        protected synchronized void beforeWrite(int n) {
            super.beforeWrite(n);
            if (getByteCount() > maxSize) {
                throw MCRErrorResponse.ofStatusCode(Response.Status.BAD_REQUEST.getStatusCode())
                    .withErrorCode(MCRErrorCodeConstants.MCRDERIVATE_FILE_SIZE)
                    .withMessage("Maximum file size (" + maxSize + " bytes) exceeded.")
                    .toException();
            }
        }
    }

}
