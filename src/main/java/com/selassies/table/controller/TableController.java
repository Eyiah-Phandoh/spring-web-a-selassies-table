package com.selassies.table.controller;

import com.selassies.table.dto.TableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.TableService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/tables")
public class TableController {

    private final TableService service;

    public TableController(TableService service) { this.service = service; }

    @Operation(summary = "List the tables")
    @ApiResponse(responseCode = "200", description = "All tables", useReturnTypeSchema = true)
    @GetMapping
    public List<TableResponse> list() { return service.list(); }

    @Operation(summary = "Fetch one table")
    @ApiResponse(responseCode = "200", description = "The table", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/UnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @GetMapping("/{id}")
    public TableResponse get(@PathVariable Long id) { return service.get(id); }

    @Operation(summary = "Add a table")
    @ApiResponse(responseCode = "201", description = "Table added", useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "URL of the new resource", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidOrUnreadableRequest")
    @PostMapping
    public ResponseEntity<TableResponse> create(@Valid @RequestBody TableRequest request) {
        TableResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/tables/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Change a table")
    @ApiResponse(responseCode = "200", description = "The changed table", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", ref = "#/components/responses/InvalidOrUnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @PutMapping("/{id}")
    public TableResponse update(@PathVariable Long id, @Valid @RequestBody TableRequest request) {
        return service.update(id, request);
    }

    @Operation(summary = "Remove a table")
    @ApiResponse(responseCode = "204", description = "Table removed")
    @ApiResponse(responseCode = "400", ref = "#/components/responses/UnreadableRequest")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
