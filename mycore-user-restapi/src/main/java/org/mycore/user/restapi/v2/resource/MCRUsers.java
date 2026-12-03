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

package org.mycore.user.restapi.v2.resource;

import static org.mycore.restapi.v2.MCRRestStatusCode.BAD_REQUEST;
import static org.mycore.restapi.v2.MCRRestStatusCode.CONFLICT;
import static org.mycore.restapi.v2.MCRRestStatusCode.CREATED;
import static org.mycore.restapi.v2.MCRRestStatusCode.FORBIDDEN;
import static org.mycore.restapi.v2.MCRRestStatusCode.NOT_FOUND;
import static org.mycore.restapi.v2.MCRRestStatusCode.NO_CONTENT;
import static org.mycore.restapi.v2.MCRRestStatusCode.OK;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.mycore.frontend.jersey.MCRCacheControl;
import org.mycore.restapi.MCRRestConstants;
import org.mycore.restapi.annotations.MCRAccessControlExposeHeaders;
import org.mycore.restapi.annotations.MCRApiDraft;
import org.mycore.restapi.annotations.MCRRequireTransaction;
import org.mycore.restapi.converter.MCRDetailLevel;
import org.mycore.restapi.v2.MCRDetailLevelResolver;
import org.mycore.restapi.v2.MCRRestSchemaType;
import org.mycore.restapi.v2.annotation.MCRRestRequiredPermission;
import org.mycore.user.restapi.exception.MCRUserAlreadyExistsException;
import org.mycore.user.restapi.exception.MCRUserNoLocalPasswordException;
import org.mycore.user.restapi.exception.MCRUserNotFoundException;
import org.mycore.user.restapi.exception.MCRUserPasswordNotAllowedException;
import org.mycore.user.restapi.exception.MCRUserValidationException;
import org.mycore.user.restapi.v2.MCRUserObjectMapper;
import org.mycore.user.restapi.v2.MCRUserService;
import org.mycore.user.restapi.v2.dto.MCRCreateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRSetPasswordRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUserDetail;
import org.mycore.user.restapi.v2.dto.MCRUserStandard;
import org.mycore.user.restapi.v2.dto.MCRUserSummary;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.fge.jsonpatch.JsonPatch;
import com.github.fge.jsonpatch.JsonPatchException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * REST resource for user management.
 *
 * <p>Provides CRUD endpoints under {@code /users}. All endpoints require the
 * {@code manage-user} permission.
 *
 * <p>The level of detail in GET responses can be controlled via the
 * {@code Accept} header parameter defined in {@link MCRDetailLevel}:
 * <ul>
 *   <li>{@link MCRDetailLevel#SUMMARY} -> minimal user info</li>
 *   <li>{@link MCRDetailLevel#DETAILED} -> full user info</li>
 *   <li>{@link MCRDetailLevel#NORMAL} -> standard user info (default)</li>
 * </ul>
 *
 * @see MCRUserService
 */
@MCRApiDraft("MCRUsers")
@Path("/users")
public class MCRUsers {

    private static final String PERMISSION_MANAGE_USER = "manage-user";
    private static final String PARAM_USER_ID = "user_id";
    private static final String PARAM_ID = "id";
    private static final String PARAM_REALM = "realm";
    private static final String PARAM_NAME = "name";
    private static final String PARAM_EMAIL = "email";
    private static final String FIELD_PASSWORD_HINT = "passwordHint";
    private static final String PASSWORD_HINT_POINTER = "/" + FIELD_PASSWORD_HINT;
    private static final String FIELD_ID = "id";
    private static final String FIELD_LOCKED = "locked";
    private static final Set<String> PATCHABLE_FIELDS = Arrays.stream(MCRUserPatchState.class.getRecordComponents())
        .map(RecordComponent::getName)
        .collect(Collectors.toUnmodifiableSet());
    private static final Set<String> READ_ONLY_FIELDS = Arrays.stream(MCRUserDetail.class.getRecordComponents())
        .map(RecordComponent::getName)
        .filter(name -> !PATCHABLE_FIELDS.contains(name))
        .collect(Collectors.toUnmodifiableSet());
    private static final String DEFAULT_OFFSET_STR = "0";
    private static final String DEFAULT_LIMIT_STR = "100";
    static final String TAG_MCR_USER = "mcr_user";
    private static final String DESC_USER_NOT_FOUND = "User not found";
    static final String DESC_INVALID_BODY_CONTENT = "Invalid body";
    private static final String DESC_PASSWORD_NOT_ALLOWED = "Caller is not permitted to change the password";

    @Context
    private UriInfo uriInfo;

    @Context
    ContainerRequestContext request;

    private final MCRUserService userService;

    private final ObjectMapper objectMapper;

    /**
     * Creates a new instance with the default {@link MCRUserService}.
     */
    public MCRUsers() {
        this(MCRUserService.obtainInstance(), MCRUserObjectMapper.INSTANCE);
    }

    /**
     * Creates a new instance with the given service.
     *
     * @param userService the service to use for user management operations
     * @param objectMapper the object mapper
     */
    public MCRUsers(MCRUserService userService, ObjectMapper objectMapper) {
        this.userService = userService;
        this.objectMapper = objectMapper;
    }

    /**
     * Creates a new user.
     *
     * @param createUserDto the request body containing the user data
     * @return 201 Created with the URI of the new user in the {@code Location} header
     * @throws BadRequestException if the user data is invalid
     * @throws ClientErrorException with status 409 if the user already exists
     * @throws ForbiddenException if the caller is not permitted to set the password
     */
    @Operation(
        summary = "Creates a new user",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        requestBody = @RequestBody(
            required = true,
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON,
                schema = @Schema(implementation = MCRCreateUserRequest.class)
            )
        ),
        responses = {
            @ApiResponse(
                responseCode = CREATED,
                description = "User successfully created",
                headers = @Header(
                    name = HttpHeaders.LOCATION,
                    schema = @Schema(type = "string", format = "uri"),
                    description = "URL of the new user"
                )
            ),
            @ApiResponse(responseCode = BAD_REQUEST, description = DESC_INVALID_BODY_CONTENT),
            @ApiResponse(responseCode = CONFLICT, description = "User already exists"),
            @ApiResponse(
                responseCode = FORBIDDEN,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_PASSWORD_NOT_ALLOWED
            )
        },
        tags = TAG_MCR_USER
    )
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @MCRRequireTransaction
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response createUser(MCRCreateUserRequest createUserDto) {
        try {
            String userId = userService.createUser(createUserDto).id();
            return Response.created(uriInfo.getAbsolutePathBuilder().path(userId).build()).build();
        } catch (MCRUserValidationException e) {
            throw new BadRequestException(e);
        } catch (MCRUserAlreadyExistsException e) {
            throw new ClientErrorException(Response.Status.CONFLICT, e);
        } catch (MCRUserPasswordNotAllowedException e) {
            throw new ForbiddenException(e);
        }
    }

    /**
     * Returns a single user by ID.
     *
     * @param userId the ID of the user
     * @return 200 OK with the user data at the requested detail level
     * @throws NotFoundException if no user with the given ID exists
     */
    @Operation(
        summary = "Returns a single user by ID",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        parameters = {
            @Parameter(
                name = "Accept",
                in = ParameterIn.HEADER,
                description = MCRDetailLevelResolver.DETAIL_LEVEL_DESCRIPTION,
                example = MCRDetailLevelResolver.DETAIL_LEVEL_EXAMPLE,
                schema = @Schema(type = MCRRestSchemaType.STRING)
            )
        },
        responses = {
            @ApiResponse(
                responseCode = NOT_FOUND,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_USER_NOT_FOUND
            ),
            @ApiResponse(
                responseCode = OK,
                description = "User found at the requested detail level",
                content = {
                    @Content(
                        mediaType = MediaType.APPLICATION_JSON,
                        schema = @Schema(
                            oneOf = {
                                MCRUserSummary.class,
                                MCRUserStandard.class,
                                MCRUserDetail.class
                            }
                        )
                    )
                }
            )
        },
        tags = TAG_MCR_USER
    )
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("/{" + PARAM_USER_ID + "}")
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response getUser(@PathParam(PARAM_USER_ID) String userId) {
        try {
            return switch (MCRDetailLevelResolver.resolve(request)) {
                case SUMMARY -> Response.ok(userService.getUserSummary(userId)).build();
                case DETAILED -> Response.ok(userService.getUserDetail(userId)).build();
                default -> Response.ok(userService.getUserStandard(userId)).build();
            };
        } catch (MCRUserNotFoundException e) {
            throw new NotFoundException(e);
        }
    }

    /**
     * Returns a paginated list of users matching the given filter criteria.
     * Wildcards * and ? may be used for pattern parameters.
     *
     * @param idPattern a wildcard pattern for the login userid, may be null
     * @param realm the realm the user belongs to, may be null
     * @param namePattern a wildcard pattern for the person's real name, may be null
     * @param mailPattern a wildcard pattern for the person's email, may be null
     * @param offset the index of the first result to return, defaults to 0
     * @param limit the maximum number of results to return, defaults to 100
     * @return a paginated list of matching users
     */
    @Operation(
        summary = "Lists all users",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        parameters = {
            @Parameter(
                name = "Accept",
                in = ParameterIn.HEADER,
                description = MCRDetailLevelResolver.DETAIL_LEVEL_DESCRIPTION,
                example = MCRDetailLevelResolver.DETAIL_LEVEL_EXAMPLE,
                schema = @Schema(type = MCRRestSchemaType.STRING)
            )
        },
        responses = @ApiResponse(
            responseCode = OK,
            description = "List of all users at the requested detail level",
            content = {
                @Content(
                    mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(
                        type = "array",
                        oneOf = {
                            MCRUserSummary.class,
                            MCRUserStandard.class,
                            MCRUserDetail.class
                        }
                    )
                )
            },
            headers = {
                @Header(
                    name = MCRRestConstants.HEADER_X_TOTAL_COUNT,
                    schema = @Schema(type = MCRRestSchemaType.INTEGER)
                )
            }),
        tags = TAG_MCR_USER
    )
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @MCRCacheControl(
        maxAge = @MCRCacheControl.Age(time = 0, unit = TimeUnit.SECONDS),
        noCache = @MCRCacheControl.FieldArgument(active = true)
    )
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    @MCRAccessControlExposeHeaders({ MCRRestConstants.HEADER_X_TOTAL_COUNT })
    public Response listUsers(
        @QueryParam(PARAM_ID)
        @Parameter(description = "Wildcard pattern for the login user name. Supports * and ?", example = "admin*")
        String idPattern,

        @QueryParam(PARAM_NAME)
        @Parameter(description = "Wildcard pattern for the user's real name. Supports * and ?", example = "John*")
        String namePattern,

        @QueryParam(PARAM_EMAIL)
        @Parameter(
            description = "Wildcard pattern for the user's email address. Supports * and ?",
            example = "*@example.com"
        )
        String mailPattern,

        @QueryParam(PARAM_REALM)
        @Parameter(description = "Realm the user belongs to", example = "local")
        String realm,

        @QueryParam(MCRRestConstants.PARAM_OFFSET)
        @DefaultValue(DEFAULT_OFFSET_STR)
        @Parameter(
            description = "Index of the first result to return",
            schema = @Schema(type = MCRRestSchemaType.INTEGER, format = "int32", defaultValue = DEFAULT_OFFSET_STR)
        )
        int offset,

        @QueryParam(MCRRestConstants.PARAM_LIMIT)
        @DefaultValue(DEFAULT_LIMIT_STR)
        @Parameter(
            description = "Maximum number of results to return",
            schema = @Schema(type = MCRRestSchemaType.INTEGER, format = "int32", defaultValue = DEFAULT_LIMIT_STR)
        )
        int limit
    ) {
        MCRUserService.MCRUserFilter filter
            = new MCRUserService.MCRUserFilter(idPattern, realm, namePattern, mailPattern);

        return switch (MCRDetailLevelResolver.resolve(request)) {
            case SUMMARY -> pageResponse(userService.listSummary(filter, offset, limit));
            case DETAILED -> pageResponse(userService.listDetail(filter, offset, limit));
            default -> pageResponse(userService.listStandard(filter, offset, limit));
        };
    }

    /**
     * Updates an existing user.
     *
     * @param userId the ID of the user to update
     * @param updateUserDto the request body containing the updated user data
     * @return 204 No Content
     * @throws NotFoundException if no user with the given ID exists
     * @throws BadRequestException if the user data is invalid, or a password was given and the
     *         user is not in the local realm
     * @throws ForbiddenException if a password was given and the caller is not permitted to
     *         change it
     */
    @Operation(
        summary = "Updates an existing user by ID",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        requestBody = @RequestBody(
            required = true,
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON,
                schema = @Schema(implementation = MCRUpdateUserRequest.class)
            )
        ),
        responses = {
            @ApiResponse(
                responseCode = NOT_FOUND,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_USER_NOT_FOUND
            ),
            @ApiResponse(
                responseCode = BAD_REQUEST,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_INVALID_BODY_CONTENT
            ),
            @ApiResponse(
                responseCode = FORBIDDEN,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_PASSWORD_NOT_ALLOWED
            ),
            @ApiResponse(responseCode = NO_CONTENT, description = "User successfully updated"),
        },
        tags = TAG_MCR_USER
    )
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Path("/{" + PARAM_USER_ID + "}")
    @MCRRequireTransaction
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response updateUser(@PathParam(PARAM_USER_ID) String userId, MCRUpdateUserRequest updateUserDto) {
        try {
            userService.updateUser(userId, updateUserDto);
            return Response.noContent().build();
        } catch (MCRUserNotFoundException e) {
            throw new NotFoundException(e);
        } catch (MCRUserValidationException | MCRUserNoLocalPasswordException e) {
            throw new BadRequestException(e);
        } catch (MCRUserPasswordNotAllowedException e) {
            throw new ForbiddenException(e);
        }
    }

    /**
     * Patches an existing user.
     *
     * @param userId the ID of the user to update
     * @param patch the json patch
     * @return 204 No Content
     * @throws NotFoundException if no user with the given ID exists
     * @throws BadRequestException if the patch is invalid or contains forbidden fields
     */
    @Operation(
        summary = "Patches an existing user by ID",
        description = "Applies a JSON patch (RFC 6902) to the detailed view of the user. "
            + "Patchable paths are /name, /email, /passwordHint, /locked, /validUntil, /attributes, /owner and /roles. "
            + "replace also works on a patchable field without a value, remove on such a field has no effect, "
            + "test, copy and move from such a field fail. "
            + "After the patch, locked must be true or false, so it cannot be removed or set to null. "
            + "The password hint is not part of the detailed view and cannot be read by the patch: "
            + "it is kept unless the patch sets or removes /passwordHint with add, replace, remove, copy or move. "
            + "Operations that target other paths, such as /id, /lastLogin, /owns, /password or unknown fields, "
            + "are rejected; test and copy from /id, /lastLogin and /owns are allowed. "
            + "When the whole document is replaced, id may be omitted or null but not changed, lastLogin and owns "
            + "are ignored, and all other patchable fields are replaced: omitted fields are cleared, locked must be "
            + "given, and the stored password hint is kept unless the new document contains passwordHint.",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        requestBody = @RequestBody(
            required = true,
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_PATCH_JSON,
                schema = @Schema(
                    type = "array",
                    example = "[{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"John\"}]"
                )
            )
        ),
        responses = {
            @ApiResponse(
                responseCode = NOT_FOUND,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_USER_NOT_FOUND
            ),
            @ApiResponse(
                responseCode = BAD_REQUEST,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_INVALID_BODY_CONTENT
            ),
            @ApiResponse(responseCode = NO_CONTENT, description = "User successfully patched"),
        },
        tags = TAG_MCR_USER
    )
    @PATCH
    @Consumes(MediaType.APPLICATION_JSON_PATCH_JSON)
    @Path("/{" + PARAM_USER_ID + "}")
    @MCRRequireTransaction
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response patchUser(@PathParam(PARAM_USER_ID) String userId, JsonPatch patch) {
        if (patch == null) {
            throw new BadRequestException("request body is required");
        }
        try {
            MCRUserService.MCRUserPatchSource source = userService.getPatchSource(userId);
            JsonNode operations = objectMapper.valueToTree(patch);
            JsonNode original = objectMapper.valueToTree(source.user());
            JsonNode user = original;
            for (JsonNode operation : operations) {
                requirePatchablePaths(operation);
                user = applyOperation(user, operation);
            }
            if (!user.isObject()) {
                throw new MCRUserValidationException("patched user must be a JSON object");
            }
            requireOnlyPatchableChanges(original, user);
            if (!user.path(FIELD_LOCKED).isBoolean()) {
                throw new MCRUserValidationException("locked must be true or false");
            }
            MCRUserPatchState state = objectMapper.treeToValue(user, MCRUserPatchState.class);
            String passwordHint = user.has(FIELD_PASSWORD_HINT) ? state.passwordHint()
                : removesPasswordHint(operations) ? null : source.passwordHint();
            userService.updateUser(userId, state.toUpdateRequest(passwordHint));
            return Response.noContent().build();
        } catch (MCRUserNotFoundException e) {
            throw new NotFoundException(e);
        } catch (MCRUserValidationException e) {
            throw new BadRequestException(e);
        } catch (IOException | JsonPatchException e) {
            throw new BadRequestException("Cannot patch user: " + e.getMessage(), e);
        }
    }

    private static JsonNode applyOperation(JsonNode user, JsonNode operation) throws IOException, JsonPatchException {
        String op = operation.path("op").asText();
        String path = operation.path("path").asText();
        boolean missingField = path.startsWith("/") && PATCHABLE_FIELDS.contains(path.substring(1))
            && !user.has(path.substring(1));
        if (missingField && "remove".equals(op)) {
            return user;
        }
        ObjectNode effective = operation.deepCopy();
        if (missingField && "replace".equals(op)) {
            effective.put("op", "add");
        }
        return JsonPatch.fromJson(JsonNodeFactory.instance.arrayNode().add(effective)).apply(user);
    }

    private static void requirePatchablePaths(JsonNode operation) {
        String op = operation.path("op").asText();
        String path = operation.path("path").asText();
        String from = operation.path("from").asText();
        String rejected = switch (op) {
            case "add", "replace" -> path.isEmpty() || isPatchable(path) ? null : path;
            case "remove", "copy" -> isPatchable(path) ? null : path;
            case "move" -> isPatchable(from) ? (isPatchable(path) ? null : path) : from;
            default -> null;
        };
        if (rejected != null) {
            String pointer = rejected.isEmpty() ? "\"\"" : rejected;
            throw new MCRUserValidationException("Operation " + op + " on " + pointer + " is not allowed");
        }
    }

    private static boolean isPatchable(String pointer) {
        if (!pointer.startsWith("/")) {
            return false;
        }
        String field = pointer.substring(1).split("/", 2)[0];
        return PATCHABLE_FIELDS.contains(field);
    }

    private static void requireOnlyPatchableChanges(JsonNode original, JsonNode patched) {
        for (Map.Entry<String, JsonNode> property : patched.properties()) {
            String field = property.getKey();
            if (FIELD_ID.equals(field)) {
                if (!property.getValue().isNull() && !property.getValue().equals(original.path(FIELD_ID))) {
                    throw new MCRUserValidationException(field + " cannot be patched");
                }
            } else if (!READ_ONLY_FIELDS.contains(field) && !PATCHABLE_FIELDS.contains(field)) {
                throw new MCRUserValidationException(field + " is not a field of a user");
            }
        }
    }

    private static boolean removesPasswordHint(JsonNode operations) {
        for (JsonNode operation : operations) {
            String op = operation.path("op").asText();
            if (("remove".equals(op) && PASSWORD_HINT_POINTER.equals(operation.path("path").asText()))
                || ("move".equals(op) && PASSWORD_HINT_POINTER.equals(operation.path("from").asText()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sets the password of an existing user.
     *
     * @param userId the ID of the user whose password should be set
     * @param setPasswordDto the request body containing the new password
     * @return 204 No Content
     * @throws NotFoundException if no user with the given ID exists
     * @throws BadRequestException if the new password is invalid
     * @throws ForbiddenException if the caller is not permitted to change the password
     */
    @Operation(
        summary = "Sets the password of an existing user",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        requestBody = @RequestBody(
            required = true,
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON,
                schema = @Schema(implementation = MCRSetPasswordRequest.class)
            )
        ),
        responses = {
            @ApiResponse(
                responseCode = NOT_FOUND,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_USER_NOT_FOUND
            ),
            @ApiResponse(
                responseCode = BAD_REQUEST,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_INVALID_BODY_CONTENT
            ),
            @ApiResponse(
                responseCode = FORBIDDEN,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_PASSWORD_NOT_ALLOWED
            ),
            @ApiResponse(responseCode = NO_CONTENT, description = "Password successfully set"),
        },
        tags = TAG_MCR_USER
    )
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Path("/{" + PARAM_USER_ID + "}/password")
    @MCRRequireTransaction
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response setUserPassword(@PathParam(PARAM_USER_ID) String userId, MCRSetPasswordRequest setPasswordDto) {
        try {
            userService.setPassword(userId, setPasswordDto);
            return Response.noContent().build();
        } catch (MCRUserNotFoundException e) {
            throw new NotFoundException(e);
        } catch (MCRUserValidationException | MCRUserNoLocalPasswordException e) {
            throw new BadRequestException(e);
        } catch (MCRUserPasswordNotAllowedException e) {
            throw new ForbiddenException(e);
        }
    }

    /**
     * Deletes a user by ID.
     *
     * @param userId the ID of the user to delete
     * @return 204 No Content
     * @throws NotFoundException if no user with the given ID exists
     */
    @Operation(
        summary = "Deletes a user by ID",
        security = @SecurityRequirement(name = PERMISSION_MANAGE_USER),
        responses = {
            @ApiResponse(
                responseCode = NOT_FOUND,
                content = @Content(mediaType = MediaType.TEXT_PLAIN),
                description = DESC_USER_NOT_FOUND
            ),
            @ApiResponse(responseCode = NO_CONTENT, description = "User successfully deleted"),
        },
        tags = TAG_MCR_USER
    )
    @DELETE
    @Path("/{" + PARAM_USER_ID + "}")
    @MCRRequireTransaction
    @MCRRestRequiredPermission(PERMISSION_MANAGE_USER)
    public Response deleteUser(@PathParam(PARAM_USER_ID) String userId) {
        try {
            userService.deleteUser(userId);
            return Response.noContent().build();
        } catch (MCRUserNotFoundException e) {
            throw new NotFoundException(e);
        }
    }

    private <T> Response pageResponse(MCRUserService.MCRUserPage<T> page) {
        return Response.ok(page.users())
            .header(MCRRestConstants.HEADER_X_TOTAL_COUNT, page.total())
            .build();
    }

    /**
     * Internal representation of a user's state after applying a JSON patch.
     *
     * <p>Used as an intermediate DTO during patch operations to deserialize the patched
     * {@link org.mycore.user.restapi.v2.dto.MCRUserDetail} JSON into a structured object
     * before converting it to a {@link MCRUpdateUserRequest}. The stored password hint is never part of the patched
     * JSON, so {@code passwordHint} is only present if the patch sets it.
     *
     * <p>Unknown fields are ignored during deserialization because the patched JSON still contains the read-only
     * fields of {@link org.mycore.user.restapi.v2.dto.MCRUserDetail} like {@code id} or {@code lastLogin}.
     * Changes to {@code id} and fields that are neither patchable nor read-only are rejected before
     * deserialization, {@code lastLogin} and {@code owns} are ignored.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    protected record MCRUserPatchState(
        String name,
        String email,
        String passwordHint,
        boolean locked,
        Instant validUntil,
        Map<String, String> attributes,
        String owner,
        List<String> roles
    ) {
        /**
         * Converts this patch state to an {@link MCRUpdateUserRequest}.
         *
         * @param passwordHint the password hint to store
         * @return a new {@link MCRUpdateUserRequest} with the same field values and the given password hint
         */
        public MCRUpdateUserRequest toUpdateRequest(String passwordHint) {
            return new MCRUpdateUserRequest(
                name(), email(), null, passwordHint,
                locked(), validUntil(), attributes(), owner(), roles()
            );
        }
    }

}
