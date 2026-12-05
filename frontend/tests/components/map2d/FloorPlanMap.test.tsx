import type { ReactElement } from "react";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, vi } from "vitest";
import { FloorPlanMap, type FloorPlanMapProps } from "@/components/map2d/FloorPlanMap";
import { TooltipProvider } from "@/components/ui/Tooltip";
import { BUILDING, EDGES, FLOORS, LOCATIONS, NODES, ROUTE } from "../../support/mapFixture";

function renderMap(overrides: Partial<FloorPlanMapProps> = {}) {
  const props: FloorPlanMapProps = {
    building: BUILDING,
    floors: FLOORS,
    nodes: NODES,
    edges: EDGES,
    locations: LOCATIONS,
    selectedFloorId: 1,
    ...overrides,
  };
  const ui = (p: FloorPlanMapProps): ReactElement => <FloorPlanMap {...p} />;
  const result = render(ui(props), { wrapper: TooltipProvider });
  return {
    ...result,
    rerenderMap: (next: Partial<FloorPlanMapProps>) => result.rerender(ui({ ...props, ...next })),
  };
}

function cleanupAndRender(overrides: Partial<FloorPlanMapProps>) {
  cleanup();
  return renderMap(overrides);
}

function mapRegion() {
  return screen.getByRole("region", { name: /^Map of NEXUS Demo Block/ });
}

// The setup file installs `matchMedia` as a mock; replace and restore it by assignment so the
// override cannot leak into later tests.
const originalMatchMedia = window.matchMedia;

function mockReducedMotion(matches: boolean) {
  window.matchMedia = (query: string) =>
    ({
      matches: query.includes("prefers-reduced-motion") ? matches : false,
      media: query,
      onchange: null,
      addEventListener: () => undefined,
      removeEventListener: () => undefined,
      addListener: () => undefined,
      removeListener: () => undefined,
      dispatchEvent: () => false,
    }) as MediaQueryList;
}

describe("FloorPlanMap", () => {
  afterEach(() => {
    window.matchMedia = originalMatchMedia;
    vi.restoreAllMocks();
  });

  it("labels the map with building and floor and draws only that floor's rooms", () => {
    const { rerenderMap } = renderMap();
    expect(mapRegion()).toHaveAccessibleName("Map of NEXUS Demo Block, Ground");
    expect(document.querySelector("[data-location-id='11']")).toBeInTheDocument();
    expect(document.querySelector("[data-location-id='31']")).not.toBeInTheDocument();

    rerenderMap({ selectedFloorId: 2 });
    expect(mapRegion()).toHaveAccessibleName("Map of NEXUS Demo Block, Floor 1");
    expect(document.querySelector("[data-location-id='31']")).toBeInTheDocument();
    expect(document.querySelector("[data-location-id='11']")).not.toBeInTheDocument();
  });

  it("makes rooms focusable buttons that select on click and Enter", async () => {
    const user = userEvent.setup();
    const onLocationSelect = vi.fn();
    renderMap({ onLocationSelect, selectedLocationId: 12 });

    const hall = screen.getByRole("button", { name: "Main Hall, G01" });
    expect(hall).toHaveAttribute("aria-pressed", "false");
    expect(screen.getByRole("button", { name: "Restroom, G02" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );

    await user.click(hall);
    expect(onLocationSelect).toHaveBeenLastCalledWith(11);

    hall.focus();
    await user.keyboard("{Enter}");
    expect(onLocationSelect).toHaveBeenCalledTimes(2);
  });

  it("does not make rooms interactive without a callback", () => {
    renderMap();
    expect(screen.queryByRole("button", { name: "Main Hall, G01" })).not.toBeInTheDocument();
  });

  it("draws the route segment on the current floor with endpoint and transition markers", async () => {
    const user = userEvent.setup();
    const onFloorChange = vi.fn();
    const { rerenderMap } = renderMap({ route: ROUTE, onFloorChange });

    const core = document.querySelector("[data-appearance='primary'] [data-route-core]");
    expect(core?.getAttribute("points")?.split(" ")).toHaveLength(4);
    expect(screen.getByRole("img", { name: "From" })).toBeInTheDocument();
    expect(screen.queryByRole("img", { name: "To" })).not.toBeInTheDocument();
    expect(document.querySelectorAll("[data-chevron]").length).toBeGreaterThan(0);

    const transition = screen.getByRole("button", { name: "To 1 ↑: continue on Floor 1, up" });
    expect(transition).toHaveTextContent("To 1 ↑");
    await user.click(transition);
    expect(onFloorChange).toHaveBeenCalledWith(2);

    rerenderMap({ selectedFloorId: 2 });
    expect(screen.getByRole("img", { name: "To" })).toBeInTheDocument();
    expect(screen.queryByRole("img", { name: "From" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /continue on/ })).not.toBeInTheDocument();
  });

  it("frames the route and offers reset to route", () => {
    renderMap({ route: ROUTE });
    expect(screen.getByRole("button", { name: "Reset to route" })).toBeInTheDocument();
  });

  it("shows blocked edges with the reason as the badge name", () => {
    renderMap();
    expect(screen.getByRole("img", { name: "Corridor C blocked: Cleaning" })).toBeInTheDocument();
    expect(document.querySelector("[data-blocked-edge-id='504']")).toHaveAttribute(
      "stroke-dasharray",
      "6 4",
    );
  });

  it("marks an elevator unavailable when all its elevator edges are unavailable", () => {
    renderMap({
      edges: EDGES.map((e) => (e.id === 520 ? { ...e, available: false } : e)),
    });
    expect(screen.getByRole("img", { name: "Elevator A unavailable" })).toBeInTheDocument();
  });

  it("shows room names only when the room is large enough on screen", async () => {
    const user = userEvent.setup();
    renderMap();
    const label = () => document.querySelector("[data-label-for='12']");
    expect(label()).toHaveTextContent("G02");
    expect(label()).not.toHaveTextContent("Restroom");

    await user.click(screen.getByRole("button", { name: "Zoom in" }));
    expect(label()).toHaveTextContent("Restroom");

    await user.click(screen.getByRole("button", { name: "Zoom out" }));
    await user.click(screen.getByRole("button", { name: "Zoom out" }));
    expect(label()).toHaveTextContent("G02");
    expect(label()).not.toHaveTextContent("Restroom");
  });

  it("supports keyboard zoom, pan and reset while focused", async () => {
    const user = userEvent.setup();
    renderMap();
    const region = mapRegion();
    const roomX = () =>
      Number(document.querySelector("[data-location-id='11']")?.getAttribute("x"));
    const roomWidth = () =>
      Number(document.querySelector("[data-location-id='11']")?.getAttribute("width"));

    region.focus();
    const initialWidth = roomWidth();
    await user.keyboard("+");
    expect(roomWidth()).toBeGreaterThan(initialWidth);

    const beforePan = roomX();
    await user.keyboard("{ArrowRight}");
    expect(roomX()).toBeLessThan(beforePan);

    await user.keyboard("0");
    expect(roomWidth()).toBeCloseTo(initialWidth);
    expect(screen.getByRole("button", { name: "Zoom out" })).toBeEnabled();
  });

  it("stops zooming out at 1.5× the fitted floor", async () => {
    const user = userEvent.setup();
    renderMap();
    const zoomOut = screen.getByRole("button", { name: "Zoom out" });
    for (let i = 0; i < 5; i += 1) {
      if (!zoomOut.hasAttribute("disabled")) {
        await user.click(zoomOut);
      }
    }
    expect(zoomOut).toBeDisabled();
  });

  it("picks a node from a room or the nearest pickable node in pick mode", async () => {
    const user = userEvent.setup();
    const onNodePick = vi.fn();
    const onLocationSelect = vi.fn();
    renderMap({ pickMode: true, onNodePick, onLocationSelect });

    await user.click(screen.getByRole("button", { name: "Main Hall, G01" }));
    expect(onNodePick).toHaveBeenLastCalledWith(102);
    expect(onLocationSelect).not.toHaveBeenCalled();

    // Fallback viewport 640×480 with 48 px padding: 40×24 m floor → 13.6 px/m, offset
    // (48, 76.8). Click 4 px right of the entrance node at (2, 12).
    const scale = 13.6;
    const region = mapRegion();
    vi.spyOn(region, "getBoundingClientRect").mockReturnValue(new DOMRect(0, 0, 640, 480));
    fireEvent.click(region, { clientX: 48 + 2 * scale + 4, clientY: 76.8 + 12 * scale });
    expect(onNodePick).toHaveBeenLastCalledWith(101);
  });

  it("draws the graph and explored layers only when asked", () => {
    const { rerenderMap } = renderMap();
    expect(document.querySelector("[data-layer='graph']")).not.toBeInTheDocument();
    expect(document.querySelector("[data-layer='explored']")).not.toBeInTheDocument();

    rerenderMap({
      layers: { graph: true },
      exploration: { visitedNodeIds: [101, 102, 204], frontierNodeIds: [103, 202] },
    });
    // Frontier nodes are outlined, not filled; only the one on this floor (103) is drawn.
    const frontier = document.querySelectorAll("[data-frontier-node-id]");
    expect([...frontier].map((n) => n.getAttribute("data-frontier-node-id"))).toEqual(["103"]);
    expect(frontier[0]).toHaveAttribute("fill", "none");
    expect(document.querySelectorAll("[data-layer='graph'] [data-node-id]")).toHaveLength(5);
    expect(document.querySelectorAll("[data-explored-node-id]")).toHaveLength(2);
    // The current node (204) is on another floor, so no ring is drawn here.
    expect(document.querySelector("[data-explored-current]")).not.toBeInTheDocument();
  });

  it("draws a comparison route dashed and a previous route inactive", () => {
    renderMap({ route: ROUTE, comparisonRoute: ROUTE, previousRoute: ROUTE });
    const comparison = document.querySelector("[data-appearance='comparison'] [data-route-core]");
    expect(comparison).toHaveAttribute("stroke-dasharray", "12 8");
    expect(document.querySelector("[data-appearance='inactive']")).toBeInTheDocument();
  });

  it("draws the route on with animation, or instantly under reduced motion", () => {
    const { unmount } = renderMap({ route: ROUTE });
    const animated = document.querySelector("[data-appearance='primary'] [data-route-core]");
    expect(animated).toHaveAttribute("pathLength", "1");
    expect(animated?.getAttribute("class")).toContain("animate-route-draw");
    unmount();

    mockReducedMotion(true);
    renderMap({ route: ROUTE });
    const instant = document.querySelector("[data-appearance='primary'] [data-route-core]");
    expect(instant).not.toHaveAttribute("pathLength");
    expect(instant?.getAttribute("class") ?? "").not.toContain("animate-route-draw");
  });

  it("pulses only the requested blocked badges", () => {
    renderMap({ pulseEdgeIds: [504] });
    const badge = screen.getByRole("img", { name: /Corridor C blocked/ });
    expect(
      within(badge).getByText("Corridor C blocked: Cleaning", { selector: "title" }),
    ).toBeInTheDocument();
    expect(badge.querySelector(".animate-blocked-pulse")).toBeInTheDocument();
  });

  it("never calls the API", () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch");
    renderMap({ route: ROUTE, onLocationSelect: () => undefined });
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it("renders page overlays and the legend trigger", async () => {
    const user = userEvent.setup();
    renderMap({ overlays: <p>Floor selector here</p> });
    expect(screen.getByText("Floor selector here")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Map legend" }));
    expect(await screen.findByText("Blocked corridor")).toBeInTheDocument();
    expect(screen.getByText("Reset view", { selector: "dd" })).toBeInTheDocument();
  });

  it("renders a decorative illustration with no controls, focus stops or accessible content", () => {
    const { container } = renderMap({
      decorative: true,
      route: ROUTE,
      onFloorChange: () => undefined,
    });
    const root = container.firstElementChild;
    expect(root).toHaveAttribute("aria-hidden", "true");
    expect(root).not.toHaveAttribute("tabindex");
    expect(screen.queryByRole("region")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Zoom in" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Map legend" })).not.toBeInTheDocument();
    // The route is still drawn, but the view frames the whole floor rather than the route.
    expect(document.querySelector("[data-appearance='primary']")).toBeInTheDocument();
    const slab = document.querySelector("[data-layer='floor-slab']");
    expect(Number(slab?.getAttribute("width"))).toBeCloseTo(40 * 13.6);
  });

  it("frames the route in the area left uncovered by a drawer and moves the controls clear", () => {
    renderMap({ route: ROUTE });
    const routeX = () =>
      document
        .querySelector("[data-appearance='primary'] [data-route-core]")
        ?.getAttribute("points")
        ?.split(" ")
        .map((point) => Number(point.split(",")[0])) ?? [];
    expect(Math.max(...routeX())).toBeGreaterThan(640 - 300);
    cleanupAndRender({ route: ROUTE, fitInsets: { right: 300 } });
    expect(Math.max(...routeX())).toBeLessThanOrEqual(640 - 300);
    expect(document.querySelector("[data-map-controls]")).toHaveStyle({
      transform: "translate(-300px, 0px)",
    });
  });

  it("keeps some context around a very short route segment", () => {
    renderMap({ route: { nodeIds: [101, 102], edgeIds: [501] } });
    const slab = document.querySelector("[data-layer='floor-slab']");
    // 8 m segment framed with at least 16 m of floor across 544 px → ≤ 34 px per metre.
    expect(Number(slab?.getAttribute("width")) / 40).toBeLessThanOrEqual(34 + 1e-6);
  });
});
