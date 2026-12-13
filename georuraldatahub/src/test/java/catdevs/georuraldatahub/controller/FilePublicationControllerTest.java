package catdevs.georuraldatahub.controller;

import catdevs.georuraldatahub.security.CurrentUserService;
import catdevs.georuraldatahub.service.BucketService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class FilePublicationControllerTest {
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final CurrentUserService users = mock(CurrentUserService.class);
    final BucketService bucket = mock(BucketService.class);
    final FilePublicationController controller = new FilePublicationController(jdbc, users, bucket);

    @Test void refusesIneligibleVersion() {
        assertThrows(ResponseStatusException.class, () -> controller.publish(1, 2));
        verifyNoInteractions(bucket);
    }

    @Test void auditsOnlySuccessfulTransition() {
        when(users.currentUserId()).thenReturn(9L);
        when(jdbc.queryForList(anyString(), eq(String.class), eq(1L), eq(2L)))
                .thenReturn(java.util.List.of("tratada/a"));
        when(bucket.objectEtag("tratada/a")).thenReturn("etag");
        when(jdbc.update(contains("MAX(ver_numero)"), eq(1L), eq(2L), eq("tratada/a"), eq(1L)))
                .thenReturn(1, 0);
        controller.publish(1, 2);
        assertThrows(ResponseStatusException.class, () -> controller.publish(1, 2));
        verify(jdbc).update(contains("PUBLICACAO"), eq(9L), eq(1L), anyString());
    }
}
