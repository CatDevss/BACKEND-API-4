package catdevs.georuraldatahub.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import catdevs.georuraldatahub.entity.*;
import catdevs.georuraldatahub.entity.enums.*;
import catdevs.georuraldatahub.processing.*;
import catdevs.georuraldatahub.repository.*;
import catdevs.georuraldatahub.util.GeoJsonFeatureExtractor;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class SpatialLayerCompatibilityTest {
    private final DatasetRepository datasets = mock(DatasetRepository.class);
    private final FileRepository files = mock(FileRepository.class);
    private final VersionRepository versions = mock(VersionRepository.class);
    private final LayerRepository layers = mock(LayerRepository.class);
    private final FeatureService features = mock(FeatureService.class);
    private final BucketService bucket = mock(BucketService.class);
    private final TreatmentService treatments = mock(TreatmentService.class);
    private final jakarta.persistence.EntityManager manager = mock(jakarta.persistence.EntityManager.class);
    private final LegacySpatialLayerStore legacy = new LegacySpatialLayerStore(datasets, files, versions, layers, features, manager);
    private final SpatialLayerService service = new SpatialLayerService(legacy, layers, bucket, treatments);

    @Test void existingRouteDelegatesToTrackedTreatmentAfterMigration() throws Exception {
        when(treatments.isEnabled()).thenReturn(true);
        var result = mock(JpaTreatmentStore.View.class);
        when(result.layerId()).thenReturn(30L);
        when(result.outputCount()).thenReturn(2);
        when(treatments.startForDataset(1L, 7L, 3L)).thenReturn(result);
        var layer = new Layer(); layer.setId(30L); layer.setName("tratada"); layer.setGeometryType(GeometryType.POLYGON); layer.setSrid(4326);
        when(layers.findById(30L)).thenReturn(Optional.of(layer));
        var response = service.createLayerFromFile(1L, 7L, 3L);
        assertEquals(30L, response.layerId()); assertEquals(2, response.featureCount());
        verifyNoInteractions(datasets, versions, bucket, features, files);
    }

    private Version prepare() {
        var dataset = new Dataset(); dataset.setId(1L);
        var file = new catdevs.georuraldatahub.entity.File(); file.setId(7L); file.setName("teste.geojson"); file.setFormatFile("geojson");
        dataset.getFiles().add(file); when(datasets.findById(1L)).thenReturn(Optional.of(dataset));
        when(datasets.findLockedById(1L)).thenReturn(Optional.of(dataset));
        when(files.findLockedById(7L)).thenReturn(Optional.of(file));
        var version = new Version(); version.setId(10L); version.setVersionNumber(2); version.setFile(file); version.setStatus(VersionStatus.TRATADA);
        version.setLocation("tratada/teste.geojson");
        when(versions.findFirstByFile_IdAndStatusInAndLocationStartingWithOrderByVersionNumberDesc(7L, java.util.Set.of(VersionStatus.TRATADA, VersionStatus.PUBLICADA), "tratada/"))
                .thenReturn(Optional.of(version));
        when(versions.findById(10L)).thenReturn(Optional.of(version));
        when(versions.findFirstByFile_IdOrderByVersionNumberDesc(7L)).thenReturn(Optional.of(version));
        when(versions.saveAndFlush(any())).thenAnswer(i -> { Version output = i.getArgument(0); output.setId(11L); return output; });
        when(layers.saveAndFlush(any())).thenAnswer(i -> {
            Layer layer = i.getArgument(0); layer.setId(30L);
            assertEquals(VersionStatus.BRUTA,layer.getVersion().getStatus());
            assertEquals(VersionStatus.TRATADA,version.getStatus());
            assertNotSame(version,layer.getVersion());
            when(layers.existsByVersion_File_Id(7L)).thenReturn(true);
            return layer;
        });
        when(features.insertBatch(eq(30L), eq(4326), any())).thenReturn(1);
        return version;
    }

    private com.fasterxml.jackson.databind.JsonNode content() throws Exception {
        return new ObjectMapper().readTree("""
            {"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[-51,-25]},"properties":{}}]}
            """);
    }

    @Test void priorVectorLoadStillWorksBeforeTheNewTablesAreEnabled() throws Exception {
        var version = prepare();
        when(bucket.readGeoJson(version.getLocation())).thenReturn(content());
        var result = service.createLayerFromFile(1L, 7L, null);
        assertEquals(1, result.featureCount()); assertEquals(VersionStatus.TRATADA, version.getStatus());
        verify(treatments, never()).startForDataset(any(), any(), any());
        var order = inOrder(bucket, files, features, versions);
        order.verify(bucket).readGeoJson(version.getLocation());
        order.verify(files).findLockedById(7L);
        order.verify(features).insertBatch(any(), anyInt(), any());
        order.verify(versions).saveAndFlush(argThat(v -> v != version && v.getVersionNumber()==3 && v.getStatus()==VersionStatus.TRATADA));
    }

    @Test void secondLoadOfSameSnapshotCannotCreateDuplicateLayer() throws Exception {
        prepare();
        var input = legacy.load(1L, 7L);
        var extraction = GeoJsonFeatureExtractor.extract(content());
        legacy.complete(input, extraction);
        var error = assertThrows(ResponseStatusException.class, () -> legacy.complete(input, extraction));
        assertEquals(409, error.getStatusCode().value());
        verify(layers, times(1)).saveAndFlush(any());
        verify(features, times(1)).insertBatch(any(), anyInt(), any());
    }

    @Test void readFailureDoesNotStartPersistenceOrApproveVersion() throws Exception {
        var version = prepare();
        when(bucket.readGeoJson(version.getLocation())).thenThrow(new java.io.IOException("Storage offline"));
        assertThrows(java.io.IOException.class, () -> service.createLayerFromFile(1L, 7L, null));
        assertEquals(VersionStatus.TRATADA, version.getStatus());
        verify(layers,never()).saveAndFlush(any());
        verifyNoInteractions(features, files);
        verify(versions, never()).saveAndFlush(any());
    }

    @Test void refreshesStateAfterLockToDetectRevokedApprovalHiddenByRequestCache() throws Exception {
        var version = prepare();
        var input = legacy.load(1L, 7L);
        doAnswer(call -> { version.setStatus(VersionStatus.QUARENTENA); return null; }).when(manager).refresh(version);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> legacy.complete(input, GeoJsonFeatureExtractor.extract(content()))).getStatusCode().value());
        verify(layers,never()).saveAndFlush(any());
        verifyNoInteractions(features);
    }
}
