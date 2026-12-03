package catdevs.georuraldatahub.controller;

import catdevs.georuraldatahub.security.CurrentUserService;
import catdevs.georuraldatahub.security.Permissions;
import catdevs.georuraldatahub.service.BucketService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class FilePublicationController {
    private final JdbcTemplate jdbc;
    private final CurrentUserService users;
    private final BucketService bucket;

    public FilePublicationController(JdbcTemplate jdbc, CurrentUserService users, BucketService bucket) {
        this.jdbc = jdbc;
        this.users = users;
        this.bucket = bucket;
    }

    @PostMapping("/arquivos/{fileId}/versoes/{number}/publicar")
    @PreAuthorize(Permissions.FILES_PUBLISH)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void publish(@PathVariable long fileId, @PathVariable long number) {
        long actor = users.currentUserId();
        var conflict = new ResponseStatusException(HttpStatus.CONFLICT,
                "Somente a versão atual tratada pode ser publicada. Atualize a lista.");
        var locations = jdbc.queryForList("""
                SELECT ver_localizacao FROM versao WHERE arq_id=? AND ver_numero=?
                AND ver_status='TRATADA' AND ver_localizacao LIKE 'tratada/%'
                """, String.class, fileId, number);
        if (locations.isEmpty()) throw conflict;
        String location = locations.getFirst();
        if (bucket.objectEtag(location) == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Arquivo tratado indisponível.");
        int changed = jdbc.update("""
                UPDATE versao SET ver_status='PUBLICADA'
                WHERE arq_id=? AND ver_numero=? AND ver_status='TRATADA' AND ver_localizacao=?
                AND ver_numero=(SELECT MAX(ver_numero) FROM versao WHERE arq_id=?)
                """, fileId, number, location, fileId);
        if (changed != 1) throw conflict;
        // A trigger VERSAO identifica o responsável pela ingestão. Registrar também quem aprovou.
        jdbc.update("""
                INSERT INTO auditoria (usr_id, arq_id, aud_entidade, aud_acao, aud_detalhes)
                VALUES (?, ?, 'PUBLICACAO', 'UPDATE', ?)
                """, actor, fileId, "Versão " + number + " aprovada e publicada no catálogo interno.");
    }
}
