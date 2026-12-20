package com.taskflow.project;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

import com.taskflow.common.ApiExceptionHandler.Problem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ProjectController.PATH)
public class ProjectController {

    static final String PATH = "/api/v1/projects";

    private static final String INVALID_INPUT = "The request is not valid";
    private static final String NOT_FOUND = "The project does not exist or belongs to another user";
    private static final String NAME_TAKEN = "The user already has a project with this name";

    private final ProjectService service;

    public ProjectController(ProjectService service) {
        this.service = service;
    }

    @Operation(
            operationId = "listProjects",
            summary = "List the current user's projects, most recently created first")
    @ApiResponse(
            responseCode = "200",
            description = "All projects; an empty array if there are none",
            content = @Content(
                    mediaType = APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(implementation = ProjectResponse.class))))
    @GetMapping
    public List<ProjectResponse> list() {
        return service.list().stream().map(ProjectResponse::from).toList();
    }

    @Operation(operationId = "createProject", summary = "Create a project")
    @ApiResponse(
            responseCode = "201",
            description = "Project created",
            headers = @Header(
                    name = "Location",
                    description = "Path of the new project",
                    schema = @Schema(type = "string")),
            content = @Content(
                    mediaType = APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProjectResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = INVALID_INPUT,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @ApiResponse(
            responseCode = "409",
            description = NAME_TAKEN,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @PostMapping
    public ResponseEntity<ProjectResponse> create(@Valid @RequestBody ProjectRequest request) {
        ProjectResponse project = ProjectResponse.from(service.create(request));
        return ResponseEntity.created(URI.create(PATH + "/" + project.id())).body(project);
    }

    @Operation(
            operationId = "updateProject",
            summary = "Replace a project's name and description",
            description = "Both values are replaced. A missing, null or blank description removes it. "
                    + "If two updates overlap, the last one wins.")
    @ApiResponse(
            responseCode = "200",
            description = "Project updated",
            content = @Content(
                    mediaType = APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ProjectResponse.class)))
    @ApiResponse(
            responseCode = "400",
            description = INVALID_INPUT,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @ApiResponse(
            responseCode = "404",
            description = NOT_FOUND,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @ApiResponse(
            responseCode = "409",
            description = NAME_TAKEN,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @PutMapping("/{id}")
    public ProjectResponse update(@PathVariable long id, @Valid @RequestBody ProjectRequest request) {
        return ProjectResponse.from(service.update(id, request));
    }

    @Operation(operationId = "deleteProject", summary = "Permanently delete a project and everything in it")
    @ApiResponse(responseCode = "204", description = "Project deleted")
    @ApiResponse(
            responseCode = "400",
            description = INVALID_INPUT,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @ApiResponse(
            responseCode = "404",
            description = NOT_FOUND,
            content = @Content(
                    mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = Problem.class)))
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        service.delete(id);
    }
}
