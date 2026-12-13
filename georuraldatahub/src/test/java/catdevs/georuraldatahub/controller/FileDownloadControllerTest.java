package catdevs.georuraldatahub.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import catdevs.georuraldatahub.entity.File;
import catdevs.georuraldatahub.exception.GlobalExceptionHandler;
import catdevs.georuraldatahub.repository.FileRepository;
import catdevs.georuraldatahub.service.BucketService;
import catdevs.georuraldatahub.service.FileService;

class FileDownloadControllerTest {
    private final FileRepository files = mock(FileRepository.class);
    private final BucketService bucket = mock(BucketService.class);
    private final FileService service = new FileService(files, null, null, null, null, null, bucket, null, null, null);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new FileDownloadController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void servesTheCataloguedObjectAsAnAttachmentAndClosesItsStream() throws Exception {
        var file = new File();
        file.setName("Vegetação.csv");
        file.setLocation("bruta/fontes/2/vegetacao.csv");
        byte[] bytes = "tipo,area\nNativa,42\n".getBytes(StandardCharsets.UTF_8);
        var input = org.mockito.Mockito.spy(new ByteArrayInputStream(bytes));
        when(files.findById(12L)).thenReturn(Optional.of(file));
        when(bucket.openObject(file.getLocation())).thenReturn(input);

        var response = mvc.perform(get("/arquivos/12/download"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse();
        var disposition = ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertThat(disposition.isAttachment()).isTrue();
        assertThat(disposition.getFilename()).isEqualTo(file.getName());
        verify(input).close();
    }

    @Test
    void returnsNotFoundWithoutLookingInTheBucketForAnUnknownFile() throws Exception {
        when(files.findById(13L)).thenReturn(Optional.empty());
        mvc.perform(get("/arquivos/13/download")).andExpect(status().isNotFound());
        verifyNoInteractions(bucket);
    }
}
