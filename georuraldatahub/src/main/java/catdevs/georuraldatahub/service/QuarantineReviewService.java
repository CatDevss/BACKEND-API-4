package catdevs.georuraldatahub.service;

import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import catdevs.georuraldatahub.collection.DownloadedMultipartFile;
import catdevs.georuraldatahub.dto.QuarantineResponseDTO;
import catdevs.georuraldatahub.entity.File;
import catdevs.georuraldatahub.entity.Quarantine;
import catdevs.georuraldatahub.processing.ProcessingProperties;
import catdevs.georuraldatahub.validation.RecordValidationResult;

@Service
public class QuarantineReviewService {
    private final QuarantineService quarantine;
    private final FileService files;
    private final BucketService bucket;
    private final ProcessingProperties limits;

    public QuarantineReviewService(QuarantineService quarantine, FileService files, BucketService bucket,
            ProcessingProperties limits) {
        this.quarantine = quarantine;
        this.files = files;
        this.bucket = bucket;
        this.limits = limits;
    }

    @Transactional(rollbackFor = Exception.class)
    public ReviewResult review(Long id, Long userId, Map<Integer, String> corrections, MultipartFile replacement)
            throws Exception {
        Quarantine record = quarantine.lockForReview(id, userId);
        File original = record.getFile();
        if (original == null) throw new IllegalArgumentException("A quarentena não possui arquivo vinculado.");
        MultipartFile candidate = replacement == null ? correctedFile(original, corrections) : replacement;
        var source = record.getIngestion().getDictionary().getSource();
        var approved = files.uploadQuarantineCorrection(candidate, source.getId(), userId, id);
        String note = "Revalidação aprovada. Arquivo corrigido #" + approved.id()
                + ". Dicionário #" + approved.validation().dictionaryId()
                + " (versão " + approved.validation().dictionaryVersion() + ").";
        if (record.getTreatment() != null && !record.getTreatment().isBlank()) {
            note += " Observação anterior: " + record.getTreatment();
        }
        // A observação anterior já consta na trilha de auditoria. Prioriza o vínculo
        // com o arquivo corrigido caso o campo de 500 bytes não comporte ambos.
        if (note.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 500) {
            note = note.substring(0, note.indexOf(" Observação anterior:"));
        }
        return new ReviewResult(quarantine.completeReview(record, note), approved.id());
    }

    private MultipartFile correctedFile(File file, Map<Integer, String> corrections) throws Exception {
        String format = file.getFormatFile().toLowerCase(java.util.Locale.ROOT);
        if (!Set.of("csv", "json", "geojson").contains(format)) {
            throw new IllegalArgumentException("Para este formato, envie um arquivo corrigido.");
        }
        if (!corrections.isEmpty()) {
            var rejected = files.validationReport(file.getId()).records().stream()
                    .filter(row -> !row.valid() && row.recordIndex() >= 0)
                    .map(RecordValidationResult::recordIndex).collect(Collectors.toSet());
            if (!rejected.containsAll(corrections.keySet())
                    || corrections.values().stream().anyMatch(value -> value == null || value.isBlank())) {
                throw new IllegalArgumentException("Envie correções preenchidas apenas para índices rejeitados.");
            }
        }
        try (var input = bucket.openObject(file.getLocation())) {
            int maximum = limits.getMaxOutputBytes();
            byte[] original = input.readNBytes(maximum);
            if (input.read() != -1) throw new IllegalArgumentException("Arquivo grande demais para edição. Envie o arquivo corrigido.");
            byte[] corrected = QuarantineContent.correct(new ByteArrayInputStream(original), format, corrections);
            return new DownloadedMultipartFile(file.getName(), null, corrected);
        }
    }

    public record ReviewResult(QuarantineResponseDTO quarantine, Long approvedFileId) {
    }
}
