package catdevs.georuraldatahub.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import catdevs.georuraldatahub.security.CurrentUserService;

class BucketDeletionServiceTest {
    private static final String KEY = "demonstracao/arquivo.csv";
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final BucketService bucket = mock(BucketService.class);
    private final CurrentUserService user = mock(CurrentUserService.class);
    private final BucketDeletionService service = new BucketDeletionService(jdbc, bucket, user);

    @Test
    void rejectsLinkedObjectsBeforeCallingDelete() {
        references(1);

        assertThatThrownBy(() -> service.delete(KEY))
                .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                        org.assertj.core.api.Assertions.assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(bucket, never()).deleteObjectIfUnchanged(anyString(), anyString());
    }

    @Test
    void recordsTheActorAndDeletesOnlyTheVersionChecked() {
        references(0);

        service.delete(KEY);

        verify(jdbc).update(anyString(), eq(7L), eq("Objeto excluído do bucket: " + KEY));
        verify(bucket).deleteObjectIfUnchanged(KEY, "etag-checked");
    }

    private void references(int count) {
        when(user.currentUserId()).thenReturn(7L);
        when(bucket.objectEtag(KEY)).thenReturn("etag-checked");
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(KEY), eq(KEY), eq(KEY), eq(KEY)))
                .thenReturn(count);
    }
}
