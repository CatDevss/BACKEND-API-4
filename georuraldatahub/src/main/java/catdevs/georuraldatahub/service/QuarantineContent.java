package catdevs.georuraldatahub.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import catdevs.georuraldatahub.validation.CsvRecordValidator;

final class QuarantineContent {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    private QuarantineContent() {
    }

    static byte[] correct(InputStream original, String format, Map<Integer, String> corrections) throws IOException {
        if (corrections.isEmpty()) return original.readAllBytes();
        if ("csv".equals(format)) return correctedCsv(original, corrections);
        try {
            JsonNode root = MAPPER.readTree(original);
            if (root == null || root.hasNonNull("crs")) {
                throw new IllegalArgumentException("Envie um arquivo corrigido para este formato ou CRS.");
            }
            JsonNode rows = "FeatureCollection".equals(root.path("type").asText()) ? root.path("features") : root;
            if (rows instanceof ArrayNode array) {
                for (var entry : corrections.entrySet()) {
                    if (entry.getKey() >= array.size()) throw invalidIndex();
                    array.set(entry.getKey(), jsonRecord(entry.getValue()));
                }
            } else if (root.isObject() && corrections.size() == 1 && corrections.containsKey(0)) {
                root = jsonRecord(corrections.get(0));
            } else {
                throw invalidIndex();
            }
            return MAPPER.writeValueAsBytes(root);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Confira a sintaxe JSON dos registros corrigidos.", e);
        }
    }

    private static JsonNode jsonRecord(String text) throws JsonProcessingException {
        JsonNode parsed = MAPPER.readTree(text);
        if (parsed == null || !parsed.isObject()) {
            throw new IllegalArgumentException("Cada correção JSON deve conter um objeto.");
        }
        return parsed;
    }

    private static byte[] correctedCsv(InputStream original, Map<Integer, String> corrections) throws IOException {
        try (var reader = new CsvRecordValidator.TableReader(original)) {
            List<String> header = reader.readRecord();
            if (header == null) throw new IllegalArgumentException("O arquivo CSV está vazio.");
            String encodedHeader = CsvRecordValidator.encode(header);
            StringBuilder output = new StringBuilder(encodedHeader).append('\n');
            List<String> row;
            int index = 0;
            while ((row = reader.readRecord()) != null) {
                if (row.size() == 1 && row.getFirst().isBlank()) continue;
                String correction = corrections.get(index++);
                if (correction != null) {
                    byte[] data = (encodedHeader + "\n" + correction).getBytes(StandardCharsets.UTF_8);
                    try (var candidate = new CsvRecordValidator.TableReader(new ByteArrayInputStream(data))) {
                        candidate.readRecord();
                        row = candidate.readRecord();
                        if (row == null || row.size() != header.size() || candidate.readRecord() != null) {
                            throw new IllegalArgumentException("Cada correção CSV deve ter uma linha com as colunas do arquivo.");
                        }
                    }
                }
                output.append(CsvRecordValidator.encode(row)).append('\n');
            }
            for (int correctedIndex : corrections.keySet()) {
                if (correctedIndex >= index) throw invalidIndex();
            }
            return output.toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    private static IllegalArgumentException invalidIndex() {
        return new IllegalArgumentException("A correção contém um índice ausente no arquivo original.");
    }
}
