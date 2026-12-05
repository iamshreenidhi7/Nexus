import type { KeyboardEvent } from "react";
import type { FloorTransition } from "@/lib/map/geometry";
import type { MapNode } from "@/lib/map/types";
import { project, type ViewTransform } from "@/lib/map/viewTransform";
import { MapGlyph, type MapGlyphName } from "../glyphs";

const MARKER_PIXELS = 20;
const MARKER_GLYPH_PIXELS = 14;
const SOURCE_RADIUS_PIXELS = 6.5;
const DESTINATION_PIN_PIXELS = 24;
const TRANSITION_BADGE = { width: 56, height: 28, offsetY: -30 } as const;

const NODE_GLYPH: Partial<Record<MapNode["type"], MapGlyphName>> = {
  ELEVATOR: "elevator",
  STAIRS: "stairs",
  ENTRANCE: "entrance",
};

/** Elevator, stairs and entrance squares (DESIGN.md §6.11). */
export function AmenityMarkersLayer({
  nodes,
  transform,
  unavailableNodeIds,
}: {
  readonly nodes: readonly MapNode[];
  readonly transform: ViewTransform;
  readonly unavailableNodeIds: ReadonlySet<number>;
}) {
  const half = MARKER_PIXELS / 2;
  return (
    <g data-layer="amenities">
      {nodes.map((node) => {
        const glyph = NODE_GLYPH[node.type];
        if (glyph === undefined) {
          return null;
        }
        const p = project(transform, node);
        const isUnavailable = unavailableNodeIds.has(node.id);
        return (
          <g
            key={node.id}
            data-marker={glyph}
            data-node-id={node.id}
            {...(isUnavailable
              ? { role: "img", "aria-label": `${node.name ?? "Elevator"} unavailable` }
              : { "aria-hidden": true })}
          >
            {isUnavailable ? <title>{`${node.name ?? "Elevator"} unavailable`}</title> : null}
            <rect
              x={p.x - half}
              y={p.y - half}
              width={MARKER_PIXELS}
              height={MARKER_PIXELS}
              rx={4}
              fill="var(--color-surface-card)"
              stroke={isUnavailable ? "var(--color-danger)" : "var(--color-line-strong)"}
              strokeWidth={isUnavailable ? 2 : 1}
            />
            <MapGlyph
              name={glyph}
              x={p.x}
              y={p.y}
              size={MARKER_GLYPH_PIXELS}
              className="text-fg-primary"
            />
            {isUnavailable ? (
              <line
                x1={p.x - half + 3}
                y1={p.y + half - 3}
                x2={p.x + half - 3}
                y2={p.y - half + 3}
                stroke="var(--color-danger)"
                strokeWidth={2}
                strokeLinecap="round"
              />
            ) : null}
          </g>
        );
      })}
    </g>
  );
}

/** "From" hollow circle and "To" pin (DESIGN.md §6.11). */
export function EndpointMarkersLayer({
  source,
  destination,
  transform,
}: {
  readonly source: MapNode | null;
  readonly destination: MapNode | null;
  readonly transform: ViewTransform;
}) {
  const pin = DESTINATION_PIN_PIXELS;
  return (
    <g data-layer="endpoints">
      {source ? (
        <g role="img" aria-label="From" data-marker="source">
          <title>From</title>
          <circle
            {...centre(transform, source)}
            r={SOURCE_RADIUS_PIXELS}
            fill="var(--color-surface-base)"
            stroke="var(--color-accent-secondary)"
            strokeWidth={3}
          />
        </g>
      ) : null}
      {destination ? (
        <g
          role="img"
          aria-label="To"
          data-marker="destination"
          transform={`translate(${project(transform, destination).x} ${project(transform, destination).y})`}
        >
          <title>To</title>
          {/* Teardrop pin whose tip touches the destination node. */}
          <path
            d={`M 0 0 C ${-pin * 0.1} ${-pin * 0.35} ${-pin / 2.4} ${-pin * 0.5} ${-pin / 2.4} ${-pin * 0.72} A ${pin / 2.4} ${pin / 2.4} 0 1 1 ${pin / 2.4} ${-pin * 0.72} C ${pin / 2.4} ${-pin * 0.5} ${pin * 0.1} ${-pin * 0.35} 0 0 Z`}
            fill="var(--color-success)"
            stroke="var(--color-surface-base)"
            strokeWidth={1.5}
          />
          <circle cx={0} cy={-pin * 0.72} r={pin / 8} fill="var(--color-surface-base)" />
        </g>
      ) : null}
    </g>
  );
}

function centre(transform: ViewTransform, node: MapNode) {
  const p = project(transform, node);
  return { cx: p.x, cy: p.y };
}

/** "To 2 ↑" badges where the route changes floor; activating one switches to that floor. */
export function TransitionBadgesLayer({
  transitions,
  transform,
  onActivate,
}: {
  readonly transitions: readonly FloorTransition[];
  readonly transform: ViewTransform;
  readonly onActivate?: ((floorId: number) => void) | undefined;
}) {
  const { width, height, offsetY } = TRANSITION_BADGE;
  return (
    <g data-layer="transitions">
      {transitions.map((transition) => {
        const p = project(transform, transition.node);
        const arrow = transition.direction === "up" ? "↑" : "↓";
        // WCAG 2.5.3 (Label in Name): the accessible name starts with the visible "To 2 ↑".
        const label = `To ${transition.targetFloor.shortLabel} ${arrow}: continue on ${transition.targetFloor.name}, ${transition.direction}`;
        const activate = () => onActivate?.(transition.targetFloor.id);
        const onKeyDown = (event: KeyboardEvent<SVGGElement>) => {
          if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            activate();
          }
        };
        return (
          <g
            key={`${transition.node.id}-${transition.targetFloor.id}`}
            data-transition-to={transition.targetFloor.id}
            transform={`translate(${p.x - width / 2} ${p.y + offsetY - height / 2})`}
            {...(onActivate
              ? {
                  role: "button",
                  tabIndex: 0,
                  "aria-label": label,
                  onClick: activate,
                  onKeyDown,
                  className: "cursor-pointer",
                }
              : { role: "img", "aria-label": label })}
          >
            <rect
              width={width}
              height={height}
              rx={4}
              fill="var(--color-surface-card)"
              stroke="var(--color-accent)"
              strokeWidth={1.5}
            />
            <text
              x={width / 2}
              y={height / 2}
              textAnchor="middle"
              dominantBaseline="central"
              className="fill-fg-primary font-mono text-data-sm"
            >
              {`To ${transition.targetFloor.shortLabel} ${arrow}`}
            </text>
          </g>
        );
      })}
    </g>
  );
}

/** Explored nodes on the Algorithms page; the most recent one carries the accent ring (§9.7). */
export function ExploredLayer({
  nodes,
  frontierNodes = [],
  currentNodeId,
  transform,
}: {
  readonly nodes: readonly MapNode[];
  /** Discovered but not yet explored: outlined, not filled (DESIGN.md §9.7). */
  readonly frontierNodes?: readonly MapNode[];
  readonly currentNodeId: number | null;
  readonly transform: ViewTransform;
}) {
  return (
    <g aria-hidden="true" data-layer="explored">
      {frontierNodes.map((node) => (
        <circle
          key={`frontier-${node.id}`}
          data-frontier-node-id={node.id}
          {...centre(transform, node)}
          r={5}
          fill="none"
          stroke="var(--color-accent-secondary)"
          strokeWidth={1.5}
          strokeDasharray="2 2"
        />
      ))}
      {nodes.map((node) => {
        const p = project(transform, node);
        return (
          <circle
            key={node.id}
            data-explored-node-id={node.id}
            cx={p.x}
            cy={p.y}
            r={5}
            fill="var(--color-map-route-explored)"
          />
        );
      })}
      {nodes
        .filter((node) => node.id === currentNodeId)
        .map((node) => (
          <circle
            key="current"
            data-explored-current
            {...centre(transform, node)}
            r={6}
            fill="none"
            stroke="var(--color-accent)"
            strokeWidth={2}
          />
        ))}
    </g>
  );
}
