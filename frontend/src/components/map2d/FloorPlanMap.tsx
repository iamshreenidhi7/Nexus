"use client";

import {
  useCallback,
  useEffect,
  useId,
  useMemo,
  useRef,
  useState,
  type KeyboardEvent,
  type MouseEvent,
  type PointerEvent,
  type ReactNode,
} from "react";
import { useReducedMotion } from "@/hooks/useReducedMotion";
import { cn } from "@/lib/cn";
import {
  indexById,
  nearestNode,
  routeRunsOnFloor,
  routeTransitionsOnFloor,
  unavailableElevatorNodeIds,
} from "@/lib/map/geometry";
import type {
  MapBuilding,
  MapEdge,
  MapExploration,
  MapFloor,
  MapLayers,
  MapLocation,
  MapNode,
  MapRoute,
} from "@/lib/map/types";
import {
  boundsForPoints,
  ensureMinimumSpan,
  fitBoundsPadded,
  MAX_PIXELS_PER_METER,
  MIN_ZOOM,
  pan,
  unproject,
  zoomAt,
  zoomBy,
  type Insets,
  type Point,
  type ViewTransform,
  type Viewport,
} from "@/lib/map/viewTransform";
import { FloorSlabLayer, GridLayer } from "./layers/BaseLayers";
import {
  BlockedEdgesLayer,
  GraphLayer,
  type CrossFloorEdge,
  type FloorEdge,
} from "./layers/GraphLayers";
import {
  AmenityMarkersLayer,
  EndpointMarkersLayer,
  ExploredLayer,
  TransitionBadgesLayer,
} from "./layers/MarkersLayer";
import { RoomLabelsLayer, RoomsLayer } from "./layers/RoomsLayer";
import { RouteLayer } from "./layers/RouteLayer";
import { Legend } from "./Legend";
import { MapControls } from "./MapControls";

/**
 * IC1 — FloorPlanMap props (ARCHITECTURE.md §4.5). Props only: the component never fetches,
 * never computes a route, and keeps only view state (zoom/pan) of its own.
 */
export interface FloorPlanMapProps {
  readonly building: MapBuilding;
  readonly floors: readonly MapFloor[];
  readonly nodes: readonly MapNode[];
  readonly edges: readonly MapEdge[];
  readonly locations: readonly MapLocation[];
  /** The floor drawn. Floor switching is owned by the page (FloorSelector). */
  readonly selectedFloorId: number;
  /** Server route (N2) or the A* result (N3). */
  readonly route?: MapRoute | null;
  /** Second path drawn dashed in accent.secondary — the Dijkstra result on Algorithms. */
  readonly comparisonRoute?: MapRoute | null;
  /** Previous route shown inactive during a reroute (DESIGN.md §9.6). */
  readonly previousRoute?: MapRoute | null;
  /** Nodes to frame instead of the whole route, e.g. the selected instruction step. */
  readonly focusNodeIds?: readonly number[] | null;
  readonly selectedLocationId?: number | null;
  /** Admin preview highlight. */
  readonly selectedNodeId?: number | null;
  readonly selectedEdgeId?: number | null;
  readonly layers?: MapLayers;
  readonly exploration?: MapExploration | null;
  /** Blocked edges whose ✕ badge pulses once (reroute step 2). */
  readonly pulseEdgeIds?: readonly number[];
  /** Map-pick mode: clicks choose a node for From/To instead of selecting a location. */
  readonly pickMode?: boolean;
  readonly onLocationSelect?: (locationId: number) => void;
  readonly onNodePick?: (nodeId: number) => void;
  /** Activated from a "To 2 ↑" floor-transition badge. */
  readonly onFloorChange?: (floorId: number) => void;
  /** Page overlays (floor selector, 2D/3D toggle) positioned by the caller. */
  readonly overlays?: ReactNode;
  /**
   * Illustration mode (Landing hero): hidden from assistive technology, not focusable, no
   * controls or gestures, and framed on the whole floor.
   */
  readonly decorative?: boolean;
  /**
   * Screen pixels on each edge covered by page UI (a drawer over the map, a bottom sheet's
   * peek). The route is framed in the uncovered part so it is never hidden behind a panel.
   */
  readonly fitInsets?: Insets | null;
  readonly className?: string;
}

/** Used until the container is measured (and in environments without layout). */
export const FALLBACK_VIEWPORT: Viewport = { width: 640, height: 480 };
/** `space.12` route framing padding (DESIGN.md §9.3). */
export const FIT_PADDING_PIXELS = 48;
/** A framed route segment shows at least this much of the floor around it. */
export const ROUTE_FIT_MIN_SPAN_METERS = 16;
export const KEYBOARD_PAN_PIXELS = 48;
export const ZOOM_STEP = 1.25;
/** Map-pick snaps to the nearest pickable node within this radius. */
export const PICK_RADIUS_METERS = 3;
const DRAG_THRESHOLD_PIXELS = 4;
const WHEEL_ZOOM_SENSITIVITY = 0.002;

interface ViewState {
  readonly key: string;
  readonly transform: ViewTransform;
}

function useViewportSize(element: HTMLDivElement | null): Viewport {
  const [size, setSize] = useState<Viewport | null>(null);
  useEffect(() => {
    if (element === null || typeof ResizeObserver === "undefined") {
      return undefined;
    }
    const observer = new ResizeObserver((entries) => {
      const box = entries[0]?.contentRect;
      if (box && box.width > 0 && box.height > 0) {
        setSize({ width: box.width, height: box.height });
      }
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, [element]);
  return size ?? FALLBACK_VIEWPORT;
}

function floorBounds(floor: MapFloor) {
  return { minX: 0, minY: 0, maxX: floor.widthMeters, maxY: floor.depthMeters };
}

/**
 * Accessible SVG floor-plan map used by Navigate, Explore, Algorithms and the Admin preview.
 * Layers (ARCHITECTURE.md §4.5): grid → floor slab → rooms → edges → blocked edges → routes →
 * nodes/markers → labels. Geometry is projected to screen space so strokes, markers and
 * labels keep their DESIGN.md pixel sizes at every zoom.
 */
export function FloorPlanMap({
  building,
  floors,
  nodes,
  edges,
  locations,
  selectedFloorId,
  route = null,
  comparisonRoute = null,
  previousRoute = null,
  focusNodeIds = null,
  selectedLocationId = null,
  selectedNodeId = null,
  selectedEdgeId = null,
  layers = {},
  exploration = null,
  pulseEdgeIds = [],
  pickMode = false,
  onLocationSelect,
  onNodePick,
  onFloorChange,
  overlays,
  decorative = false,
  fitInsets = null,
  className,
}: FloorPlanMapProps) {
  const id = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const hintId = `${id}-hint`;
  const reducedMotion = useReducedMotion();
  const [container, setContainer] = useState<HTMLDivElement | null>(null);
  const viewport = useViewportSize(container);

  const floorsById = useMemo(() => indexById(floors), [floors]);
  const nodesById = useMemo(() => indexById(nodes), [nodes]);
  const floor = floorsById.get(selectedFloorId) ?? floors[0];

  const floorId = floor?.id ?? Number.NaN;
  const floorNodes = useMemo(() => nodes.filter((n) => n.floorId === floorId), [nodes, floorId]);
  const floorLocations = useMemo(
    () => locations.filter((l) => l.floorId === floorId),
    [locations, floorId],
  );
  const { floorEdges, crossFloorEdges } = useMemo(() => {
    const within: FloorEdge[] = [];
    const across: CrossFloorEdge[] = [];
    for (const edge of edges) {
      const source = nodesById.get(edge.sourceNodeId);
      const target = nodesById.get(edge.targetNodeId);
      if (source === undefined || target === undefined) {
        continue;
      }
      const sourceHere = source.floorId === floorId;
      const targetHere = target.floorId === floorId;
      if (sourceHere && targetHere) {
        within.push({ edge, source, target });
      } else if (sourceHere || targetHere) {
        across.push({ edge, endOnFloor: sourceHere ? source : target });
      }
    }
    return { floorEdges: within, crossFloorEdges: across };
  }, [edges, nodesById, floorId]);
  const unavailableNodeIds = useMemo(
    () => unavailableElevatorNodeIds(nodes, edges),
    [nodes, edges],
  );
  const pulseSet = useMemo(() => new Set(pulseEdgeIds), [pulseEdgeIds]);

  const routeRuns = useMemo(
    () => (route ? routeRunsOnFloor(route, nodesById, floorId) : []),
    [route, nodesById, floorId],
  );
  const comparisonRuns = useMemo(
    () => (comparisonRoute ? routeRunsOnFloor(comparisonRoute, nodesById, floorId) : []),
    [comparisonRoute, nodesById, floorId],
  );
  const previousRuns = useMemo(
    () => (previousRoute ? routeRunsOnFloor(previousRoute, nodesById, floorId) : []),
    [previousRoute, nodesById, floorId],
  );
  const transitions = useMemo(
    () => (route ? routeTransitionsOnFloor(route, nodesById, floorsById, floorId) : []),
    [route, nodesById, floorsById, floorId],
  );
  const endpoints = useMemo(() => {
    const onFloor = (nodeId: number | undefined) => {
      const node = nodeId === undefined ? undefined : nodesById.get(nodeId);
      return node !== undefined && node.floorId === floorId ? node : null;
    };
    return {
      source: route ? onFloor(route.nodeIds[0]) : null,
      destination: route ? onFloor(route.nodeIds.at(-1)) : null,
    };
  }, [route, nodesById, floorId]);
  const exploredNodes = useMemo(
    () =>
      (exploration?.visitedNodeIds ?? []).flatMap((nodeId) => {
        const node = nodesById.get(nodeId);
        return node !== undefined && node.floorId === floorId ? [node] : [];
      }),
    [exploration, nodesById, floorId],
  );
  const currentExploredId = exploration?.visitedNodeIds.at(-1) ?? null;
  const frontierNodes = useMemo(
    () =>
      (exploration?.frontierNodeIds ?? []).flatMap((nodeId) => {
        const node = nodesById.get(nodeId);
        return node !== undefined && node.floorId === floorId ? [node] : [];
      }),
    [exploration, nodesById, floorId],
  );

  // Fit target: focused step → route on this floor → whole floor (DESIGN.md §9.3).
  const fitPoints = useMemo<readonly Point[]>(() => {
    if (decorative) {
      return [];
    }
    const focus = (focusNodeIds ?? []).flatMap((nodeId) => {
      const node = nodesById.get(nodeId);
      return node !== undefined && node.floorId === floorId ? [node] : [];
    });
    if (focus.length > 0) {
      return focus;
    }
    return [...routeRuns.flat(), ...comparisonRuns.flat()];
  }, [decorative, focusNodeIds, nodesById, floorId, routeRuns, comparisonRuns]);
  const hasRouteFit = fitPoints.length > 0;

  const minScale = floor ? fitBoundsPadded(floorBounds(floor), viewport, 0).scale : 1;
  const insetTop = fitInsets?.top ?? 0;
  const insetRight = fitInsets?.right ?? 0;
  const insetBottom = fitInsets?.bottom ?? 0;
  const insetLeft = fitInsets?.left ?? 0;
  const fitted = useMemo<ViewTransform>(() => {
    if (!floor) {
      return { scale: 1, translateX: 0, translateY: 0 };
    }
    const routeBounds = boundsForPoints(fitPoints);
    const bounds = routeBounds
      ? ensureMinimumSpan(routeBounds, ROUTE_FIT_MIN_SPAN_METERS)
      : floorBounds(floor);
    return fitBoundsPadded(bounds, viewport, FIT_PADDING_PIXELS, {
      top: insetTop,
      right: insetRight,
      bottom: insetBottom,
      left: insetLeft,
    });
  }, [floor, fitPoints, viewport, insetTop, insetRight, insetBottom, insetLeft]);
  const fitKey = [
    floorId,
    fitPoints.map((p) => `${p.x},${p.y}`).join(";"),
    insetTop,
    insetRight,
    insetBottom,
    insetLeft,
  ].join("|");

  const [view, setView] = useState<ViewState | null>(null);
  const transform = view !== null && view.key === fitKey ? view.transform : fitted;

  const applyTransform = useCallback(
    (update: (current: ViewTransform) => ViewTransform) => {
      setView((previous) => ({
        key: fitKey,
        transform: update(
          previous !== null && previous.key === fitKey ? previous.transform : fitted,
        ),
      }));
    },
    [fitKey, fitted],
  );
  const resetView = useCallback(() => setView(null), []);
  const centre = useMemo(() => ({ x: viewport.width / 2, y: viewport.height / 2 }), [viewport]);
  const zoomIn = useCallback(
    () => applyTransform((t) => zoomBy(t, centre, ZOOM_STEP, minScale)),
    [applyTransform, centre, minScale],
  );
  const zoomOut = useCallback(
    () => applyTransform((t) => zoomBy(t, centre, 1 / ZOOM_STEP, minScale)),
    [applyTransform, centre, minScale],
  );

  // Wheel zoom needs a non-passive native listener so the page does not scroll.
  useEffect(() => {
    if (container === null) {
      return undefined;
    }
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const rect = container.getBoundingClientRect();
      const anchor = { x: event.clientX - rect.left, y: event.clientY - rect.top };
      const factor = Math.exp(-event.deltaY * WHEEL_ZOOM_SENSITIVITY);
      applyTransform((t) => zoomBy(t, anchor, factor, minScale));
    };
    container.addEventListener("wheel", onWheel, { passive: false });
    return () => container.removeEventListener("wheel", onWheel);
  }, [container, applyTransform, minScale]);

  // Pointer pan and two-finger pinch.
  const pointers = useRef(new Map<number, Point>());
  const gesture = useRef<{ moved: boolean; pinchDistance: number | null }>({
    moved: false,
    pinchDistance: null,
  });

  function localPoint(event: PointerEvent<HTMLDivElement> | MouseEvent<HTMLDivElement>): Point {
    const rect = event.currentTarget.getBoundingClientRect();
    return { x: event.clientX - rect.left, y: event.clientY - rect.top };
  }

  function onPointerDown(event: PointerEvent<HTMLDivElement>) {
    if (event.button !== 0 && event.pointerType === "mouse") {
      return;
    }
    if ((event.target as Element).closest("[data-map-overlay]")) {
      return;
    }
    pointers.current.set(event.pointerId, localPoint(event));
    if (pointers.current.size === 1) {
      gesture.current = { moved: false, pinchDistance: null };
    }
  }

  function onPointerMove(event: PointerEvent<HTMLDivElement>) {
    const previous = pointers.current.get(event.pointerId);
    if (previous === undefined) {
      return;
    }
    const point = localPoint(event);
    pointers.current.set(event.pointerId, point);
    const active = [...pointers.current.values()];
    if (active.length >= 2) {
      const [a, b] = active;
      if (a === undefined || b === undefined) {
        return;
      }
      const spread = Math.hypot(b.x - a.x, b.y - a.y);
      const lastSpread = gesture.current.pinchDistance;
      gesture.current = { moved: true, pinchDistance: spread };
      if (lastSpread !== null && lastSpread > 0) {
        const mid = { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 };
        applyTransform((t) => zoomAt(t, mid, t.scale * (spread / lastSpread), minScale));
      }
      return;
    }
    const delta = { x: point.x - previous.x, y: point.y - previous.y };
    if (!gesture.current.moved && Math.hypot(delta.x, delta.y) < DRAG_THRESHOLD_PIXELS) {
      pointers.current.set(event.pointerId, previous);
      return;
    }
    if (!gesture.current.moved) {
      event.currentTarget.setPointerCapture?.(event.pointerId);
    }
    gesture.current = { ...gesture.current, moved: true };
    applyTransform((t) => pan(t, delta));
  }

  function onPointerEnd(event: PointerEvent<HTMLDivElement>) {
    pointers.current.delete(event.pointerId);
    if (pointers.current.size < 2) {
      gesture.current = { ...gesture.current, pinchDistance: null };
    }
  }

  // A drag must not also select the room it ended on.
  function onClickCapture(event: MouseEvent<HTMLDivElement>) {
    if (gesture.current.moved) {
      event.stopPropagation();
      event.preventDefault();
      gesture.current = { moved: false, pinchDistance: null };
    }
  }

  const pickableNodeIds = useMemo(
    () =>
      new Set([
        ...floorLocations.map((l) => l.nodeId),
        ...floorNodes.filter((n) => n.selectable).map((n) => n.id),
      ]),
    [floorLocations, floorNodes],
  );

  function onBackgroundClick(event: MouseEvent<HTMLDivElement>) {
    if (!pickMode || !onNodePick) {
      return;
    }
    if ((event.target as Element).closest("[data-map-overlay], [role='button']")) {
      return;
    }
    const planPoint = unproject(transform, localPoint(event));
    const node = nearestNode(floorNodes, planPoint, PICK_RADIUS_METERS, (n) =>
      pickableNodeIds.has(n.id),
    );
    if (node !== null) {
      onNodePick(node.id);
    }
  }

  const activateLocation = useMemo(() => {
    if (pickMode && onNodePick) {
      return (location: MapLocation) => onNodePick(location.nodeId);
    }
    if (onLocationSelect) {
      return (location: MapLocation) => onLocationSelect(location.id);
    }
    return undefined;
  }, [pickMode, onNodePick, onLocationSelect]);

  // DESIGN.md §9.3 keyboard: arrows pan, +/− zoom, 0 resets. Only while the map has focus.
  function onKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    if ((event.target as Element).closest("[data-map-overlay]")) {
      return;
    }
    const step = KEYBOARD_PAN_PIXELS;
    const panBy: Record<string, Point> = {
      ArrowUp: { x: 0, y: step },
      ArrowDown: { x: 0, y: -step },
      ArrowLeft: { x: step, y: 0 },
      ArrowRight: { x: -step, y: 0 },
    };
    const delta = panBy[event.key];
    if (delta) {
      event.preventDefault();
      applyTransform((t) => pan(t, delta));
      return;
    }
    if (event.key === "+" || event.key === "=") {
      event.preventDefault();
      zoomIn();
    } else if (event.key === "-" || event.key === "_") {
      event.preventDefault();
      zoomOut();
    } else if (event.key === "0") {
      event.preventDefault();
      resetView();
    }
  }

  // Floor crossfade with a slide in the direction of travel (DESIGN.md §9.5).
  const [floorHistory, setFloorHistory] = useState<{
    readonly current: number;
    readonly direction: "up" | "down" | null;
  }>({ current: floorId, direction: null });
  let floorDirection = floorHistory.direction;
  if (floorHistory.current !== floorId) {
    const from = floorsById.get(floorHistory.current);
    floorDirection = from && floor && floor.level < from.level ? "down" : "up";
    setFloorHistory({ current: floorId, direction: floorDirection });
  }

  if (!floor) {
    return null;
  }

  const animate = !reducedMotion;
  const routeKey = route ? route.edgeIds.join("-") : "none";
  const label = `Map of ${building.name}, ${floor.name}`;
  const canZoomIn = transform.scale < MAX_PIXELS_PER_METER - 1e-6;
  const canZoomOut = transform.scale > minScale * MIN_ZOOM + 1e-6;

  const interaction = decorative
    ? { "aria-hidden": true }
    : {
        role: "region",
        "aria-label": label,
        "aria-describedby": hintId,
        tabIndex: 0,
        onKeyDown,
        onPointerDown,
        onPointerMove,
        onPointerUp: onPointerEnd,
        onPointerCancel: onPointerEnd,
        onClickCapture,
        onClick: onBackgroundClick,
      };

  return (
    <div
      ref={setContainer}
      data-pick-mode={pickMode || undefined}
      data-decorative={decorative || undefined}
      className={cn(
        "relative h-full w-full touch-none overflow-hidden rounded-lg border border-line-subtle bg-surface-base select-none",
        !decorative && (pickMode ? "cursor-crosshair" : "cursor-grab"),
        className,
      )}
      {...interaction}
    >
      {decorative ? null : (
        <p id={hintId} className="sr-only">
          {pickMode
            ? "Choose a room, or click near a corridor point, to set it as your start or destination."
            : "Use the arrow keys to pan, plus and minus to zoom, and 0 to reset the view."}
        </p>
      )}
      <svg
        className="absolute inset-0 z-map block size-full"
        width={viewport.width}
        height={viewport.height}
        data-floor-id={floor.id}
      >
        <GridLayer id={id} transform={transform} />
        <g
          key={floor.id}
          className={cn(
            animate &&
              floorDirection === "up" &&
              "animate-floor-enter-up motion-reduce:animate-none",
            animate &&
              floorDirection === "down" &&
              "animate-floor-enter-down motion-reduce:animate-none",
          )}
        >
          <FloorSlabLayer floor={floor} transform={transform} />
          <RoomsLayer
            locations={floorLocations}
            transform={transform}
            selectedLocationId={selectedLocationId}
            onActivate={activateLocation}
          />
          {layers.graph ? (
            <GraphLayer
              floorEdges={floorEdges}
              nodes={floorNodes}
              transform={transform}
              selectedNodeId={selectedNodeId}
              selectedEdgeId={selectedEdgeId}
            />
          ) : null}
          <BlockedEdgesLayer
            floorEdges={floorEdges}
            crossFloorEdges={crossFloorEdges}
            transform={transform}
            pulseEdgeIds={pulseSet}
            animate={animate}
          />
          {previousRuns.length > 0 ? (
            <RouteLayer
              id={`${id}-previous`}
              runs={previousRuns}
              transform={transform}
              appearance="inactive"
              drawOn={false}
            />
          ) : null}
          {comparisonRuns.length > 0 ? (
            <RouteLayer
              id={`${id}-comparison`}
              runs={comparisonRuns}
              transform={transform}
              appearance="comparison"
              drawOn={false}
            />
          ) : null}
          {routeRuns.length > 0 ? (
            <RouteLayer
              key={routeKey}
              id={`${id}-route`}
              runs={routeRuns}
              transform={transform}
              appearance="primary"
              drawOn={animate}
            />
          ) : null}
          {exploredNodes.length > 0 || frontierNodes.length > 0 ? (
            <ExploredLayer
              frontierNodes={frontierNodes}
              nodes={exploredNodes}
              currentNodeId={currentExploredId}
              transform={transform}
            />
          ) : null}
          <AmenityMarkersLayer
            nodes={floorNodes}
            transform={transform}
            unavailableNodeIds={unavailableNodeIds}
          />
          <EndpointMarkersLayer
            source={endpoints.source}
            destination={endpoints.destination}
            transform={transform}
          />
          <TransitionBadgesLayer
            transitions={transitions}
            transform={transform}
            onActivate={onFloorChange}
          />
          <RoomLabelsLayer locations={floorLocations} transform={transform} />
        </g>
      </svg>

      {decorative ? null : (
        <div
          data-map-overlay
          data-map-controls
          className="absolute right-3 bottom-3 z-map-overlay flex flex-col items-end gap-2"
          // Keep the controls clear of a drawer or sheet covering the map edge.
          style={{ transform: `translate(${-insetRight}px, ${-insetBottom}px)` }}
        >
          <div className="surface-map-overlay rounded-md p-1">
            <Legend
              showGraphSymbols={
                Boolean(layers.graph) || exploration !== null || comparisonRoute !== null
              }
            />
          </div>
          <MapControls
            onZoomIn={zoomIn}
            onZoomOut={zoomOut}
            onReset={resetView}
            canZoomIn={canZoomIn}
            canZoomOut={canZoomOut}
            resetLabel={hasRouteFit ? "Reset to route" : "Reset view"}
          />
        </div>
      )}
      {overlays && !decorative ? (
        <div
          data-map-overlay
          className="pointer-events-none absolute inset-0 z-map-overlay [&>*]:pointer-events-auto"
        >
          {overlays}
        </div>
      ) : null}
    </div>
  );
}
