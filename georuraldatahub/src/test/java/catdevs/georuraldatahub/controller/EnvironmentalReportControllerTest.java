package catdevs.georuraldatahub.controller;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import catdevs.georuraldatahub.repository.EnvironmentalLayerDataRepository;
import catdevs.georuraldatahub.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
class EnvironmentalReportControllerTest {
    @Test
    void acceptsReportParametersAndReturnsThemAsJson() throws Exception {
        var reports = mock(EnvironmentalReportService.class);
        var parameters = new ObjectMapper().readTree("""
            {"focos":[162],"inicio":"2026-11-12","fim":"2026-11-12"}
            """);
        String id = "abb21f0b-fbfe-47c1-9096-72b66f905af1";
        when(reports.create(id, 101L, "IFC", "ifc", parameters, List.of(1080L)))
            .thenReturn(Map.of("id", id, "parameters", parameters));
        var mvc = MockMvcBuilders.standaloneSetup(new EnvironmentalReportController(reports,
            mock(EnvironmentalIndicatorService.class), mock(EnvironmentalLayerDataRepository.class))).build();

        mvc.perform(post("/ambiental/relatorios").contentType(MediaType.APPLICATION_JSON).content("""
            {"id":"%s","layerId":101,"name":"IFC","indicator":"ifc","parameters":%s,"featureIds":[1080]}
            """.formatted(id, parameters)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(id))
            .andExpect(jsonPath("$.parameters.focos[0]").value(162));
    }

    @Test
    void removesReportAndCalculationOnlyWithUserParameter() throws Exception {
        var reports = mock(EnvironmentalReportService.class);
        var mvc =
            MockMvcBuilders
                .standaloneSetup(new EnvironmentalReportController(reports,
                    mock(EnvironmentalIndicatorService.class), mock(EnvironmentalLayerDataRepository.class)))
                .build();
        mvc.perform(delete("/ambiental/relatorios/r").param("usuarioId", "4"))
            .andExpect(status().isNoContent());
        mvc.perform(delete("/ambiental/calculos/21").param("usuarioId", "4"))
            .andExpect(status().isNoContent());
        mvc.perform(delete("/ambiental/calculos/21")).andExpect(status().isBadRequest());
        verify(reports).delete("r", 4);
        verify(reports).deleteCalculation(21, 4);
        verifyNoMoreInteractions(reports);
    }
}
