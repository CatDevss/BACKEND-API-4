package catdevs.georuraldatahub.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import catdevs.georuraldatahub.security.Permissions;

import catdevs.georuraldatahub.service.FileService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class GeospatialMetadataController {
    private final FileService files;

    public GeospatialMetadataController(FileService files) {
        this.files = files;
    }

    @PreAuthorize(Permissions.FILES_READ)
    @GetMapping(value = "/arquivos/{fileId}/metadados-geoespaciais", produces = MediaType.APPLICATION_JSON_VALUE)
    public String metadata(@PathVariable Long fileId) throws Exception {
        return files.geospatialMetadata(fileId).toString();
    }
}
