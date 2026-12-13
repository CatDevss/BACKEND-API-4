package catdevs.georuraldatahub.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import catdevs.georuraldatahub.security.Permissions;

import catdevs.georuraldatahub.dto.*;
import catdevs.georuraldatahub.service.QuarantineService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import catdevs.georuraldatahub.security.CurrentUserService;
import catdevs.georuraldatahub.security.KeycloakProperties;
import catdevs.georuraldatahub.service.QuarantineReviewService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/quarentenas")
public class QuarantineController {
    private final QuarantineService service;

    private final QuarantineReviewService review;
    private final CurrentUserService currentUser;
    private final KeycloakProperties keycloak;

    public QuarantineController(QuarantineService service, QuarantineReviewService review,
            CurrentUserService currentUser, KeycloakProperties keycloak) {
        this.service = service;
        this.review = review;
        this.currentUser = currentUser;
        this.keycloak = keycloak;
    }

    @PreAuthorize(Permissions.QUARANTINE_READ)
    @GetMapping
    public ResponseEntity<QuarantinePageDTO> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) Long responsibleId, @RequestParam(required = false) Long fileId,
            @RequestParam(defaultValue = "false") boolean unassigned,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(service.list(status, responsibleId, fileId, unassigned, page, size));
    }

    @PreAuthorize(Permissions.QUARANTINE_READ)
    @GetMapping("/{id}")
    public ResponseEntity<QuarantineResponseDTO> get(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.OK).body(service.get(id));
    }

    @PreAuthorize(Permissions.QUARANTINE_MANAGE)
    @PostMapping("/{id}/assumir")
    public ResponseEntity<QuarantineResponseDTO> claim(@PathVariable Long id,
            @Valid @RequestBody QuarantineActorRequestDTO request) {
        return ResponseEntity.status(HttpStatus.OK).body(service.claim(id, actor(request.userId())));
    }

    @PreAuthorize(Permissions.QUARANTINE_MANAGE)
    @PatchMapping("/{id}/observacao")
    public ResponseEntity<QuarantineResponseDTO> updateTreatment(@PathVariable Long id,
            @Valid @RequestBody QuarantineTreatmentRequestDTO request) {
        return ResponseEntity.status(HttpStatus.OK)
                .body(service.updateTreatment(id, actor(request.userId()), request.treatment()));
    }

    @PreAuthorize(Permissions.QUARANTINE_MANAGE)
    @PostMapping("/{id}/resolver")
    public ResponseEntity<QuarantineResponseDTO> resolve(@PathVariable Long id,
            @Valid @RequestBody QuarantineTreatmentRequestDTO request) {
        return ResponseEntity.status(HttpStatus.OK).body(service.resolve(id, actor(request.userId()), request.treatment()));
    }

    @PreAuthorize(Permissions.QUARANTINE_MANAGE)
    @PostMapping(value = "/{id}/reavaliar", consumes = MediaType.APPLICATION_JSON_VALUE)
    public QuarantineReviewService.ReviewResult reviewRecords(@PathVariable Long id,
            @RequestBody ReviewRequest request) throws Exception {
        return review.review(id, actor(request.userId()),
                request.corrections() == null ? Map.of() : request.corrections(), null);
    }

    @PreAuthorize(Permissions.QUARANTINE_MANAGE)
    @PostMapping(value = "/{id}/reavaliar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public QuarantineReviewService.ReviewResult reviewFile(@PathVariable Long id, @RequestParam Long userId,
            @RequestPart("file") MultipartFile file) throws Exception {
        return review.review(id, actor(userId), Map.of(), file);
    }

    private Long actor(Long requested) {
        if (!keycloak.enabled()) return requested;
        Long authenticated = currentUser.currentUserId();
        if (requested != null && !authenticated.equals(requested)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "O usuário informado deve corresponder à sessão.");
        }
        return authenticated;
    }

    public record ReviewRequest(Long userId, Map<Integer, String> corrections) {
    }
}
