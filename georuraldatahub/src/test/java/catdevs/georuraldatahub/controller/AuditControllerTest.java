package catdevs.georuraldatahub.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import catdevs.georuraldatahub.controller.AuditController.AuditEntry;
import catdevs.georuraldatahub.controller.AuditController.AuditSummary;
import catdevs.georuraldatahub.security.CurrentUserService;

class AuditControllerTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final CurrentUserService user = mock(CurrentUserService.class);
    private final AuditController controller = new AuditController(jdbc, user);

    @Test
    void summaryAndPageUseTheSameFiltersWithInclusiveEndDate() throws Exception {
        var calls = new ArrayList<String>();
        var summary = new AuditSummary(12, 0, 0, 12);
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class),
                ArgumentMatchers.<RowMapper<AuditSummary>>any())).thenAnswer(call -> {
                    calls.add(call.getArgument(0));
                    return summary;
                });
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class),
                ArgumentMatchers.<RowMapper<AuditEntry>>any())).thenAnswer(call -> {
                    calls.add(call.getArgument(0));
                    MapSqlParameterSource params = call.getArgument(1);
                    assertThat(params.getValues())
                            .containsEntry("q", "operador")
                            .containsEntry("action", "DELETE")
                            .containsEntry("entity", "QUARENTENA")
                            .containsEntry("fromDate", Timestamp.valueOf("2026-11-20 00:00:00"))
                            .containsEntry("untilDate", Timestamp.valueOf("2026-11-25 00:00:00"))
                            .containsEntry("offsetRows", 2L)
                            .containsEntry("limitRows", 3);
                    return Collections.nCopies(3, new AuditEntry(1, null, null, null, null,
                            "QUARENTENA", "DELETE", null, null));
                });

        MockMvcBuilders.standaloneSetup(controller).build().perform(get("/auditorias")
                .param("page", "1").param("size", "2").param("q", " Operador ")
                .param("action", "DELETE").param("entity", "QUARENTENA")
                .param("from", "2026-11-20").param("to", "2026-11-24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.deletions").value(12))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));

        assertThat(calls).hasSize(2).allSatisfy(sql -> assertThat(sql)
                .contains("INSTR(LOWER(u.usr_nome), :q)", "a.aud_acao = :action", "a.aud_entidade = :entity",
                        "a.aud_data >= :fromDate", "a.aud_data < :untilDate")
                .doesNotContain("Operador", "QUARENTENA"));
        verify(user).currentUserId();
    }

    @Test
    void rejectsInvertedDatesAndInvalidActionsBeforeQuerying() {
        var start = LocalDate.of(2026, 11, 24);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> controller.list(0, 25, null, null, null, start, start.minusDays(1))).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> controller.list(0, 25, null, "DROP", null, null, null)).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(jdbc, user);
    }

    @Test
    void entityOptionsComeFromAuditEventsRatherThanOnlyTheCurrentPage() {
        when(jdbc.queryForList(anyString(), any(MapSqlParameterSource.class),
                ArgumentMatchers.eq(String.class))).thenReturn(List.of("ARQUIVO", "QUARENTENA"));
        assertThat(controller.entities()).containsExactly("ARQUIVO", "QUARENTENA");
        verify(user).currentUserId();
    }
}
