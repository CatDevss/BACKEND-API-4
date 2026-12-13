package catdevs.georuraldatahub.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class QuarantineContentTest {
    @Test
    void replacesOnlyTheRejectedCsvRecordAndPreservesQuotedValues() throws Exception {
        var original = input("nome;valor\n\"A; B\";1\n\nC;erro\nD;3\n");
        var result = QuarantineContent.correct(original, "csv", Map.of(1, "\"C\",\"2\""));

        assertThat(new String(result, StandardCharsets.UTF_8))
                .isEqualTo("\"nome\",\"valor\"\n\"A; B\",\"1\"\n\"C\",\"2\"\n\"D\",\"3\"\n");
    }

    @Test
    void rejectsCsvCorrectionsWithAdditionalRecords() {
        var original = input("name,value\nA,broken\n");
        assertThatIllegalArgumentException().isThrownBy(() ->
                QuarantineContent.correct(original, "csv", Map.of(0, "A,2\nB,3")));
    }

    @Test
    void keepsFeatureCollectionMetadataAndOtherRecords() throws Exception {
        var original = input("""
                {"type":"FeatureCollection","name":"Original","features":[{"id":1},{"id":2}]}
                """);
        var result = new ObjectMapper().readTree(
                QuarantineContent.correct(original, "geojson", Map.of(1, "{\"id\":2,\"fixed\":true}")));
        assertThat(result.path("name").asText()).isEqualTo("Original");
        assertThat(result.path("features").get(0).path("id").asInt()).isEqualTo(1);
        assertThat(result.path("features").get(1).path("fixed").asBoolean()).isTrue();
    }

    private ByteArrayInputStream input(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
