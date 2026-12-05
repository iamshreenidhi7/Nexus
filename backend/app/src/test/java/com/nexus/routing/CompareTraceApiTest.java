package com.nexus.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexus.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** N3 returns the discovery trace used to draw the search frontier (API.md N3, DESIGN.md §9.7). */
class CompareTraceApiTest extends IntegrationTest {

    @Test
    void compareReturnsDiscoveredNodesForBothAlgorithms() throws Exception {
        long source = nodeId("ENTRANCE_MAIN");
        String body = mockMvc.perform(write(post("/api/navigation/compare"), "{\"buildingId\":" + seedBuildingId()
                        + ",\"sourceNodeId\":" + source + ",\"destinationNodeId\":" + nodeId("DOOR_LAB_202") + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].discoveredNodes[0].nodeId").value(source))
                .andExpect(jsonPath("$.results[0].discoveredNodes[0].step").value(0))
                .andExpect(jsonPath("$.results[1].discoveredNodes[0].step").value(0))
                .andReturn().getResponse().getContentAsString();

        for (int result = 0; result < 2; result++) {
            List<Number> explored = JsonPath.read(body, "$.results[" + result + "].exploredNodeIds");
            List<Map<String, Number>> discovered = JsonPath.read(body, "$.results[" + result + "].discoveredNodes");
            List<Long> discoveredIds = discovered.stream().map(d -> d.get("nodeId").longValue()).toList();
            // Every explored node was discovered first, and nothing is discovered twice.
            assertThat(discoveredIds).doesNotHaveDuplicates()
                    .containsAll(explored.stream().map(Number::longValue).toList());
            assertThat(discovered).allSatisfy(d -> assertThat(d.get("step").intValue())
                    .isBetween(0, explored.size()));
        }
    }
}
