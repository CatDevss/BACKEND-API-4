package catdevs.georuraldatahub.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import catdevs.georuraldatahub.security.CurrentUserService;

@Service
public class BucketDeletionService {
    private final JdbcTemplate jdbc;
    private final BucketService bucket;
    private final CurrentUserService currentUser;

    public BucketDeletionService(JdbcTemplate jdbc, BucketService bucket, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.bucket = bucket;
        this.currentUser = currentUser;
    }

    @Transactional
    public void delete(String objectName) {
        if (objectName.isBlank() || objectName.codePoints().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nome de objeto inválido.");
        }
        Long userId = currentUser.currentUserId();
        String etag = bucket.objectEtag(objectName);
        // Inclui relatórios e artefatos associados a um original ou versão.
        Integer references = jdbc.queryForObject("""
                SELECT COUNT(*) FROM (
                    SELECT 1 FROM arquivo WHERE arq_localizacao = ?
                       OR INSTR(?, arq_localizacao || '.') = 1
                    UNION ALL
                    SELECT 1 FROM versao WHERE ver_localizacao = ?
                       OR INSTR(?, ver_localizacao || '.') = 1
                ) WHERE ROWNUM = 1
                """, Integer.class, objectName, objectName, objectName, objectName);
        if (references != null && references > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "O objeto está vinculado a um arquivo ou versão do catálogo.");
        }
        jdbc.update("""
                INSERT INTO auditoria (usr_id, aud_entidade, aud_acao, aud_detalhes)
                VALUES (?, 'BUCKET', 'DELETE', ?)
                """, userId, "Objeto excluído do bucket: " + objectName);
        bucket.deleteObjectIfUnchanged(objectName, etag);
    }
}
