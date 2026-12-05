import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, vi } from "vitest";
import { AlgorithmsView, ALGORITHMS_MESSAGES } from "@/app/algorithms/AlgorithmsView";
import { ExploreView } from "@/app/explore/ExploreView";
import type { CompareResponse } from "@/lib/api/types";
import { NavigateSessionProvider } from "@/state/NavigateSessionContext";
import { BUILDING_MAP, FOUND_ROUTE } from "../support/buildingMap";
import { jsonResponse, mockFetch, problem } from "../support/fetch";
import { resetNavigation, router, setLocation } from "../support/navigation";
import { guest, renderWithProviders } from "../support/render";

vi.mock("next/navigation", () => import("../support/navigation").then((m) => m.navigationModule));

const COMPARE: CompareResponse = {
  runs: 5,
  sameDistance: true,
  results: (["ASTAR", "DIJKSTRA"] as const).map((algorithm) => ({
    algorithm,
    status: "FOUND" as const,
    reason: null,
    nodeIds: FOUND_ROUTE.nodeIds,
    edgeIds: FOUND_ROUTE.edgeIds,
    distanceMeters: 42.5,
    pathEdgeCount: 5,
    exploredNodeCount: algorithm === "ASTAR" ? 6 : 8,
    exploredNodeIds:
      algorithm === "ASTAR"
        ? [102, 103, 104, 204, 202, 203]
        : [102, 101, 103, 104, 105, 204, 202, 203],
    discoveredNodes: [{ nodeId: 102, step: 0 }],
    averageExecutionTimeMicros: algorithm === "ASTAR" ? 40 : 60,
  })),
};

describe("Explore page", () => {
  let fetchMock: ReturnType<typeof mockFetch>;
  beforeEach(() => {
    fetchMock = mockFetch();
    resetNavigation();
    fetchMock.mockImplementation(async (input) =>
      String(input) === "/api/buildings/1/map"
        ? jsonResponse({ body: BUILDING_MAP })
        : problem(404, "NOT_FOUND"),
    );
  });
  afterEach(() => vi.unstubAllGlobals());

  it("lists the places on the current floor and filters by type", async () => {
    setLocation("/explore", "building=1&floor=1");
    renderWithProviders(<ExploreView />, { user: guest });
    const list = await screen.findByRole("list", { name: "Places on Ground" });
    expect(list.children).toHaveLength(2);
    await userEvent.setup().click(screen.getByRole("button", { name: "Restroom" }));
    expect(router.replace).toHaveBeenLastCalledWith("/explore?building=1&floor=1&type=restroom", {
      scroll: false,
    });
  });

  it("shows details with a Navigate here link", async () => {
    setLocation("/explore", "building=1&floor=2&place=31");
    renderWithProviders(<ExploreView />, { user: guest });
    expect(await screen.findByRole("heading", { name: "Networks Lab" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Navigate here/ })).toHaveAttribute(
      "href",
      "/navigate?building=1&to=l31",
    );
  });

  it("offers to clear a filter with no matches", async () => {
    setLocation("/explore", "building=1&floor=1&type=lab");
    renderWithProviders(<ExploreView />, { user: guest });
    expect(await screen.findByText("No labs on this floor.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Clear filter" })).toBeInTheDocument();
  });
});

describe("Algorithms page", () => {
  let fetchMock: ReturnType<typeof mockFetch>;
  beforeEach(() => {
    fetchMock = mockFetch();
    resetNavigation();
    window.sessionStorage.clear();
    fetchMock.mockImplementation(async (input) => {
      const url = String(input);
      if (url === "/api/buildings/1/map") return jsonResponse({ body: BUILDING_MAP });
      if (url === "/api/navigation/compare") return jsonResponse({ body: COMPARE });
      return problem(404, "NOT_FOUND");
    });
  });
  afterEach(() => vi.unstubAllGlobals());

  function renderAlgorithms() {
    return renderWithProviders(
      <NavigateSessionProvider>
        <AlgorithmsView />
      </NavigateSessionProvider>,
      { user: guest },
    );
  }

  it("asks for a start and end before running", async () => {
    setLocation("/algorithms", "building=1");
    renderAlgorithms();
    expect(await screen.findByRole("button", { name: "Run comparison" })).toBeDisabled();
    expect(screen.getAllByText(ALGORITHMS_MESSAGES.beforeRun).length).toBeGreaterThan(0);
  });

  it("runs both algorithms on the server and shows their metrics", async () => {
    setLocation("/algorithms", "building=1&from=l11&to=l31");
    renderAlgorithms();
    const run = await screen.findByRole("button", { name: "Run comparison" });
    await waitFor(() => expect(run).toBeEnabled());
    await userEvent.setup().click(run);
    expect(await screen.findByRole("table")).toBeInTheDocument();
    const call = fetchMock.mock.calls.find(([url]) => String(url) === "/api/navigation/compare");
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({
      buildingId: 1,
      sourceNodeId: 102,
      destinationNodeId: 203,
      preferences: { wheelchairAccessible: false, avoidStairs: false, preferElevator: false },
    });
  });
});
