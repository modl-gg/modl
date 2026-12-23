package gg.modl.backend.knowledgebase.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import gg.modl.backend.infrastructure.exception.GlobalExceptionHandler;
import gg.modl.backend.infrastructure.proto.ProtoBinaryHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtoJsonHttpMessageConverter;
import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.knowledgebase.service.KnowledgebaseArticleService;
import gg.modl.backend.knowledgebase.service.KnowledgebaseCategoryService;
import gg.modl.backend.knowledgebase.service.KnowledgebaseNotFound;
import gg.modl.backend.realtime.publish.RealtimeEventPublisher;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class KnowledgebaseNotFoundResponseTest {
    private KnowledgebaseCategoryService categoryService;
    private KnowledgebaseArticleService articleService;
    private RealtimeEventPublisher publisher;
    private MockMvc mockMvc;
    private Server server;

    @BeforeEach
    void setUp() {
        categoryService = mock(KnowledgebaseCategoryService.class);
        articleService = mock(KnowledgebaseArticleService.class);
        publisher = mock(RealtimeEventPublisher.class);
        server = TestServers.server("Demo", "admin@example.com");
        KnowledgebaseProtoMapper mapper = new KnowledgebaseProtoMapper();

        mockMvc = MockMvcBuilders
            .standaloneSetup(
                new PublicKnowledgebaseController(categoryService, articleService, mapper),
                new PanelKnowledgebaseController(categoryService, articleService, mapper, publisher))
            .setControllerAdvice(new GlobalExceptionHandler(new ProtobufErrorResponseWriter()))
            .setMessageConverters(new ProtoJsonHttpMessageConverter(), new ProtoBinaryHttpMessageConverter(),
                new JacksonJsonHttpMessageConverter())
            .defaultRequest(get("/").requestAttr(RequestAttribute.SERVER, server))
            .build();
    }

    @Test
    void aMissingOrHiddenPublicArticleAnswersTheCodedNotFoundBody() throws Exception {
        when(articleService.getPublicArticle(eq(server), any())).thenReturn(Optional.empty());

        expectNotFound(mockMvc.perform(get(RESTMappingV1.PUBLIC_KNOWLEDGEBASE + "/articles/hidden-article")),
            KnowledgebaseNotFound.ARTICLE_CODE);
    }

    @Test
    void aMissingPanelArticleAnswersTheCodedNotFoundBody() throws Exception {
        when(articleService.getArticle(eq(server), eq("category-1"), eq("missing"))).thenReturn(Optional.empty());

        expectNotFound(mockMvc.perform(get(RESTMappingV1.PANEL_KNOWLEDGEBASE + "/categories/category-1/articles/missing")),
            KnowledgebaseNotFound.ARTICLE_CODE);
    }

    @Test
    void deletingAMissingCategoryAnswersTheCodedNotFoundBodyWithoutInvalidating() throws Exception {
        when(categoryService.deleteCategory(server, "missing")).thenReturn(false);

        expectNotFound(mockMvc.perform(delete(RESTMappingV1.PANEL_KNOWLEDGEBASE + "/categories/missing")),
            KnowledgebaseNotFound.CATEGORY_CODE);
        verifyNoInteractions(publisher);
    }

    @Test
    void creatingAnArticleInAMissingCategoryAnswersTheCodedNotFoundBodyWithoutInvalidating() throws Exception {
        when(articleService.createArticle(eq(server), eq("missing"), any())).thenThrow(KnowledgebaseNotFound.category());

        expectNotFound(mockMvc.perform(post(RESTMappingV1.PANEL_KNOWLEDGEBASE + "/categories/missing/articles")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Lost\",\"content\":\"Body\"}")),
            KnowledgebaseNotFound.CATEGORY_CODE);
        verifyNoInteractions(publisher);
    }

    private static void expectNotFound(ResultActions result, String code) throws Exception {
        result.andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.error").exists())
            .andExpect(jsonPath("$.message").exists())
            .andExpect(jsonPath("$.code").value(code));
    }
}
