package kr.ac.cnu.campusmeal.nutrition;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

class NutritionSearchTest {
    private static final String ROUTE = "/api/tools/campusmeal/nutrition/search";
    private static final String UPSTREAM_URL =
            "https://apis.data.go.kr/1471000/FoodNtrCpntDbInfo03/getFoodNtrCpntDbInq03"
            + "?serviceKey=mock%2Bkey%2F%3D&FOOD_NM_KR=%EB%B9%84%EB%B9%94%EB%B0%A5"
            + "&pageNo=1&numOfRows=20&type=json";
    private MockRestServiceServer upstream;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        upstream = MockRestServiceServer.bindTo(builder).build();
        mvc = MockMvcBuilders.standaloneSetup(new NutritionController(
                new FoodNutritionClient(builder.build(), "mock+key/="))).build();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void returnsAllCandidatesFromTopLevelAndWrappedResponses(boolean wrapped) throws Exception {
        String payload = """
                {"header":{"resultCode":"00"},"body":{"totalCount":"3","items":[
                  {"FOOD_CD":"A","FOOD_NM_KR":"비빔밥","SERVING_SIZE":"100 g",
                   "AMT_NUM1":"142","AMT_NUM3":"6.86","AMT_NUM4":4.32,
                   "AMT_NUM6":"18.84","AMT_NUM7":"0","AMT_NUM13":"232"},
                  {"FOOD_CD":"B","FOOD_NM_KR":"비빔밥","SERVING_SIZE":"200 g",
                   "AMT_NUM1":" ","AMT_NUM3":null,"AMT_NUM4":"-"},
                  {"FOOD_CD":"C","FOOD_NM_KR":"돌솥비빔밥"}
                ]}}
                """;
        upstream.expect(requestTo(UPSTREAM_URL)).andExpect(method(HttpMethod.GET)).andRespond(withSuccess(
                wrapped ? "{\"response\":" + payload + "}" : payload, MediaType.APPLICATION_JSON));

        mvc.perform(get(ROUTE).param("name", " 비빔밥 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("비빔밥"))
                .andExpect(jsonPath("$.totalCount").value(3))
                .andExpect(jsonPath("$.candidates.length()").value(3))
                .andExpect(jsonPath("$.candidates[0].foodCode").value("A"))
                .andExpect(jsonPath("$.candidates[0].servingSize").value("100 g"))
                .andExpect(jsonPath("$.candidates[0].energyKcal").value(142))
                .andExpect(jsonPath("$.candidates[0].proteinG").value(6.86))
                .andExpect(jsonPath("$.candidates[0].fatG").value(4.32))
                .andExpect(jsonPath("$.candidates[0].carbohydrateG").value(18.84))
                .andExpect(jsonPath("$.candidates[0].sugarsG").value(0))
                .andExpect(jsonPath("$.candidates[0].sodiumMg").value(232))
                .andExpect(jsonPath("$.candidates[0].source").value(containsString("식품의약품안전처")))
                .andExpect(jsonPath("$.candidates[0].exactMatch").value(true))
                .andExpect(jsonPath("$.candidates[1].exactMatch").value(true))
                .andExpect(jsonPath("$.candidates[2].exactMatch").value(false))
                .andExpect(jsonPath("$.candidates[0].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.candidates[1].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.candidates[2].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.candidates[1].energyKcal").value(nullValue()))
                .andExpect(jsonPath("$.candidates[1].proteinG").value(nullValue()))
                .andExpect(jsonPath("$.candidates[1].fatG").value(nullValue()))
                .andExpect(jsonPath("$.candidates[1].sodiumMg").value(nullValue()))
                .andExpect(jsonPath("$.candidates[2].servingSize").value(nullValue()));
        upstream.verify();
    }

    @Test
    void acceptsPortalEncodedKeyWithoutDoubleEncoding() throws Exception {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new FoodNutritionClient(builder.build(), " mock%2Bkey%2F%3D ");
        server.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess(
                "{\"response\":{\"header\":{\"resultCode\":\"03\"}}}", MediaType.APPLICATION_JSON));
        client.search("비빔밥", 1, 20);
        server.verify();
    }

    @Test
    void reportsAllowlistedReasonFromXmlGatewayError() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withBadRequest()
                .contentType(MediaType.APPLICATION_XML)
                .body("<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>30</returnReasonCode>"
                      + "<returnAuthMsg>mock+key/=</returnAuthMsg></cmmMsgHeader></OpenAPI_ServiceResponse>"));
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("FOOD_API_UNAVAILABLE"))
                .andExpect(jsonPath("$.reason").value("ACCESS_DENIED"))
                .andExpect(content().string(not(containsString("mock"))));
        upstream.verify();
    }

    @Test
    void identifiesInvalidTopLevelCandidateWithoutReturningTheBody() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess(
                """
                {"header":{"resultCode":"00"},"body":{"items":[{"private":"mock+key/="}]}}
                """, MediaType.APPLICATION_JSON));
        assertDiagnostic("application/json", false, "top-level-header-body-items-array");
    }

    @Test
    void readsSingleCandidateObjectFromTopLevelResponse() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("""
                {"header":{"resultCode":"00"},"body":{"totalCount":1,"items":
                  {"FOOD_CD":"A","FOOD_NM_KR":"비빔밥","AMT_NUM6":"","AMT_NUM13":0}
                }}
                """, MediaType.APPLICATION_JSON));
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates.length()").value(1))
                .andExpect(jsonPath("$.candidates[0].carbohydrateG").value(nullValue()))
                .andExpect(jsonPath("$.candidates[0].sodiumMg").value(0));
        upstream.verify();
    }

    @Test
    void readsEmptyItemsArrayFromTopLevelResponse() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("""
                {"header":{"resultCode":"00"},"body":{"totalCount":0,"items":[]}}
                """, MediaType.APPLICATION_JSON));
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.candidates.length()").value(0));
        upstream.verify();
    }

    @Test
    void identifiesTextAndEmptyResponses() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("mock+key/=", MediaType.TEXT_PLAIN));
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("  ", MediaType.APPLICATION_JSON));
        assertDiagnostic("text/plain", false, "unexpected-content-type");
        assertDiagnostic("application/json", true, "empty-body");
    }

    private void assertDiagnostic(String type, boolean empty, String stage) throws Exception {
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.reason").value("INVALID_RESPONSE"))
                .andExpect(jsonPath("$.upstream.upstreamStatus").value(200))
                .andExpect(jsonPath("$.upstream.contentType").value(type))
                .andExpect(jsonPath("$.upstream.bodyEmpty").value(empty))
                .andExpect(jsonPath("$.upstream.stage").value(stage))
                .andExpect(content().string(not(containsString("mock"))));
    }

    @Test
    void returnsEmptyArrayForNoDataCode() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess(
                """
                {"response":{"header":{"resultCode":"03"}}}
                """, MediaType.APPLICATION_JSON));
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.candidates.length()").value(0));
        upstream.verify();
    }

    @Test
    void forwardsPaginationAndHandlesEmptyPage() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL.replace("pageNo=1&numOfRows=20", "pageNo=2&numOfRows=10")))
                .andRespond(withSuccess("""
                        {"response":{"header":{"resultCode":"00"},"body":{"totalCount":1,"items":[]}}}
                        """, MediaType.APPLICATION_JSON));
        mvc.perform(get(ROUTE).param("name", "비빔밥").param("pageNo", "2").param("numOfRows", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageNo").value(2))
                .andExpect(jsonPath("$.numOfRows").value(10))
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.candidates.length()").value(0));
        upstream.verify();
    }

    @Test
    void sanitizesUpstreamHttpErrors() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withBadRequest().body("mock+key/="));
        assertUpstreamFailure();
    }

    @Test
    void sanitizesConnectionTimeout() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Timed out: " + request.getURI());
        });
        assertUpstreamFailure();
    }

    @Test
    void handlesUpstreamApplicationError() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("""
                {"response":{"header":{"resultCode":"30","resultMsg":"mock+key/="}}}
                """, MediaType.APPLICATION_JSON));
        assertUpstreamFailure();
    }

    @Test
    void handlesInvalidUpstreamJson() throws Exception {
        upstream.expect(requestTo(UPSTREAM_URL)).andRespond(withSuccess("{", MediaType.APPLICATION_JSON));
        assertUpstreamFailure();
    }

    @Test
    void rejectsInvalidInputBeforeCallingUpstream() throws Exception {
        mvc.perform(get(ROUTE).param("name", " ")).andExpect(status().isBadRequest());
        mvc.perform(get(ROUTE).param("name", "비빔밥").param("numOfRows", "999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SEARCH"));
        mvc.perform(get(ROUTE).param("name", "비빔밥").param("pageNo", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SEARCH"));
        upstream.verify();
    }

    @Test
    void handlesMissingKeyWithoutCallingUpstream() throws Exception {
        var builder = RestClient.builder();
        var noKeyServer = MockRestServiceServer.bindTo(builder).build();
        var noKeyMvc = MockMvcBuilders.standaloneSetup(
                new NutritionController(new FoodNutritionClient(builder.build(), ""))).build();
        noKeyMvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FOOD_API_NOT_CONFIGURED"));
        noKeyServer.verify();
    }

    private void assertUpstreamFailure() throws Exception {
        mvc.perform(get(ROUTE).param("name", "비빔밥"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("FOOD_API_UNAVAILABLE"))
                .andExpect(content().string(not(containsString("mock"))));
        upstream.verify();
    }
}
