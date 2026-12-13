package catdevs.georuraldatahub.controller;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import catdevs.georuraldatahub.security.CurrentUserService;
import catdevs.georuraldatahub.security.Permissions;

@RestController
@RequestMapping("/auditorias")
public class AuditController {
    private static final Set<String> ACTIONS = Set.of("INSERT", "UPDATE", "DELETE");
    private static final String EVENTS = """
             FROM auditoria a
             LEFT JOIN usuario u ON u.usr_id = a.usr_id
             WHERE 1 = 1
            """;
    private final NamedParameterJdbcTemplate jdbc;
    private final CurrentUserService currentUser;

    public AuditController(NamedParameterJdbcTemplate jdbc, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize(Permissions.AUDIT_READ)
    public AuditPage list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe page >= 0 e size entre 1 e 100.");
        }
        q = q == null ? "" : q.trim();
        if (q.length() > 200 || (entity != null && entity.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O filtro de busca excede o limite permitido.");
        }
        if (action != null && !action.isBlank() && !ACTIONS.contains(action)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe um tipo de ação válido.");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A data final deve ser igual ou posterior à inicial.");
        }
        currentUser.currentUserId();
        var filters = new StringBuilder(EVENTS);
        var params = new MapSqlParameterSource();
        if (!q.isEmpty()) {
            filters.append("""
                     AND (INSTR(LOWER(u.usr_nome), :q) > 0
                       OR INSTR(LOWER(a.aud_entidade), :q) > 0
                       OR INSTR(LOWER(a.aud_detalhes), :q) > 0
                       OR :q IN (TO_CHAR(a.aud_id), TO_CHAR(a.usr_id), TO_CHAR(a.arq_id), TO_CHAR(a.ing_id)))
                    """);
            params.addValue("q", q.toLowerCase(Locale.ROOT));
        }
        if (action != null && !action.isBlank()) {
            filters.append(" AND a.aud_acao = :action\n");
            params.addValue("action", action);
        }
        if (entity != null && !entity.isBlank()) {
            filters.append(" AND a.aud_entidade = :entity\n");
            params.addValue("entity", entity.trim());
        }
        if (from != null) {
            filters.append(" AND a.aud_data >= :fromDate\n");
            params.addValue("fromDate", Timestamp.valueOf(from.atStartOfDay()));
        }
        if (to != null) {
            filters.append(" AND a.aud_data < :untilDate\n");
            params.addValue("untilDate", Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        }
        var summary = jdbc.queryForObject("""
                SELECT COUNT(*) AS total,
                       COUNT(CASE WHEN a.aud_acao = 'INSERT' THEN 1 END) AS inclusions,
                       COUNT(CASE WHEN a.aud_acao = 'UPDATE' THEN 1 END) AS updates,
                       COUNT(CASE WHEN a.aud_acao = 'DELETE' THEN 1 END) AS deletions
                """ + filters, params, (row, index) -> new AuditSummary(row.getLong("total"),
                row.getLong("inclusions"), row.getLong("updates"), row.getLong("deletions")));
        params.addValue("offsetRows", (long) page * size).addValue("limitRows", size + 1);
        var entries = jdbc.query("""
                SELECT a.aud_id, a.usr_id, u.usr_nome, a.arq_id, a.ing_id, a.aud_entidade,
                       a.aud_acao, a.aud_detalhes, a.aud_data
                """ + filters + """
                ORDER BY a.aud_data DESC NULLS LAST, a.aud_id DESC
                OFFSET :offsetRows ROWS FETCH NEXT :limitRows ROWS ONLY
                """, params, (row, index) -> new AuditEntry(row.getLong("aud_id"), row.getObject("usr_id", Long.class),
                row.getString("usr_nome"), row.getObject("arq_id", Long.class), row.getObject("ing_id", Long.class),
                row.getString("aud_entidade"), row.getString("aud_acao"), row.getString("aud_detalhes"),
                row.getObject("aud_data", LocalDateTime.class)));
        return new AuditPage(entries.subList(0, Math.min(entries.size(), size)), page, entries.size() > size, summary);
    }

    @GetMapping("/entidades")
    @PreAuthorize(Permissions.AUDIT_READ)
    public List<String> entities() {
        currentUser.currentUserId();
        return jdbc.queryForList("""
                SELECT DISTINCT aud_entidade FROM auditoria
                 WHERE aud_entidade IS NOT NULL ORDER BY aud_entidade
                """, new MapSqlParameterSource(), String.class);
    }

    public record AuditSummary(long total, long inclusions, long updates, long deletions) {
    }

    public record AuditPage(List<AuditEntry> content, int page, boolean hasNext, AuditSummary summary) {
    }

    public record AuditEntry(long id, Long userId, String userName, Long fileId, Long ingestionId, String entity,
            String action, String details, LocalDateTime timestamp) {
    }
}
