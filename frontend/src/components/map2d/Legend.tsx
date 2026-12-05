"use client";

import { Accessibility, Info } from "lucide-react";
import type { ReactNode } from "react";
import { Popover } from "radix-ui";
import { IconButton } from "@/components/ui/IconButton";
import { GlyphIcon, type MapGlyphName } from "./glyphs";

interface LegendProps {
  /** Show the navigation node/edge and explored-node symbols (Admin, Algorithms). */
  readonly showGraphSymbols?: boolean;
}

const SWATCH = "inline-flex size-icon-md shrink-0 items-center justify-center";

function Swatch({ children }: { readonly children: ReactNode }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 20 20" className={SWATCH}>
      {children}
    </svg>
  );
}

function GlyphSwatch({ name }: { readonly name: MapGlyphName }) {
  return (
    <span
      aria-hidden="true"
      className={`${SWATCH} rounded-sm border border-line-strong bg-surface-card text-fg-primary`}
    >
      <GlyphIcon name={name} className="size-icon-sm" />
    </span>
  );
}

const SHORTCUTS: readonly (readonly [string, string])[] = [
  ["Arrow keys", "Pan"],
  ["+ / −", "Zoom in / out"],
  ["0", "Reset view"],
  ["Tab, Enter", "Choose a room"],
];

/** Legend popover listing every map symbol and the keyboard shortcuts (DESIGN.md §6.10, §11.2). */
export function Legend({ showGraphSymbols = false }: LegendProps) {
  const rows: readonly (readonly [ReactNode, string])[] = [
    [
      <Swatch key="route">
        <line
          x1="2"
          y1="10"
          x2="18"
          y2="10"
          stroke="var(--color-accent)"
          strokeWidth="4"
          strokeLinecap="round"
        />
      </Swatch>,
      "Your route",
    ],
    [
      <Swatch key="source">
        <circle
          cx="10"
          cy="10"
          r="5"
          fill="var(--color-surface-base)"
          stroke="var(--color-accent-secondary)"
          strokeWidth="3"
        />
      </Swatch>,
      "Start (From)",
    ],
    [
      <Swatch key="destination">
        <circle cx="10" cy="9" r="6" fill="var(--color-success)" />
        <circle cx="10" cy="9" r="2" fill="var(--color-surface-base)" />
      </Swatch>,
      "Destination (To)",
    ],
    [
      <Swatch key="blocked">
        <line
          x1="1"
          y1="10"
          x2="19"
          y2="10"
          stroke="var(--color-danger)"
          strokeWidth="3"
          strokeDasharray="6 4"
        />
        <circle cx="10" cy="10" r="5" fill="var(--color-danger)" />
      </Swatch>,
      "Blocked corridor",
    ],
    [<GlyphSwatch key="elevator" name="elevator" />, "Elevator"],
    [<GlyphSwatch key="stairs" name="stairs" />, "Stairs"],
    [<GlyphSwatch key="entrance" name="entrance" />, "Entrance"],
    [
      <span key="restroom" aria-hidden="true" className={`${SWATCH} text-fg-secondary`}>
        <GlyphIcon name="restroom" className="size-icon-sm" />
      </span>,
      "Restroom",
    ],
    [
      <span key="facility" aria-hidden="true" className={`${SWATCH} text-fg-secondary`}>
        <GlyphIcon name="facility" className="size-icon-sm" />
      </span>,
      "Facility",
    ],
    [
      <span key="accessible" aria-hidden="true" className={`${SWATCH} text-fg-secondary`}>
        <Accessibility className="size-icon-sm" />
      </span>,
      "Accessible connection (shown in details)",
    ],
  ];
  const graphRows: readonly (readonly [ReactNode, string])[] = showGraphSymbols
    ? [
        [
          <Swatch key="node">
            <line
              x1="1"
              y1="10"
              x2="19"
              y2="10"
              stroke="var(--color-map-corridor)"
              strokeWidth="2"
            />
            <circle cx="10" cy="10" r="4" fill="var(--color-map-node)" />
          </Swatch>,
          "Navigation node and edge",
        ],
        [
          <Swatch key="explored">
            <circle cx="10" cy="10" r="5" fill="var(--color-map-route-explored)" />
          </Swatch>,
          "Explored node",
        ],
        [
          <Swatch key="frontier">
            <circle
              cx="10"
              cy="10"
              r="5"
              fill="none"
              stroke="var(--color-accent-secondary)"
              strokeWidth="1.5"
              strokeDasharray="2 2"
            />
          </Swatch>,
          "Frontier (reached, not yet explored)",
        ],
        [
          <Swatch key="comparison">
            <line
              x1="1"
              y1="10"
              x2="19"
              y2="10"
              stroke="var(--color-accent-secondary)"
              strokeWidth="4"
              strokeDasharray="6 4"
            />
          </Swatch>,
          "Dijkstra path (dashed)",
        ],
      ]
    : [];

  return (
    <Popover.Root>
      <Popover.Trigger asChild>
        <IconButton label="Map legend" icon={<Info />} hideTooltip />
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          side="left"
          align="end"
          sideOffset={8}
          className="z-popover w-menu rounded-md border border-line-strong bg-surface-card p-4 text-small text-fg-primary shadow-level-3"
        >
          <h2 className="text-overline text-fg-secondary uppercase">Map legend</h2>
          <ul className="mt-2 flex flex-col gap-2">
            {[...rows, ...graphRows].map(([swatch, label]) => (
              <li key={label} className="flex items-center gap-3">
                {swatch}
                <span>{label}</span>
              </li>
            ))}
          </ul>
          <h2 className="mt-4 text-overline text-fg-secondary uppercase">Keyboard (map focused)</h2>
          <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1">
            {SHORTCUTS.map(([keys, action]) => (
              <div key={keys} className="contents">
                <dt>
                  <kbd className="text-data-sm text-fg-primary">{keys}</kbd>
                </dt>
                <dd className="text-fg-secondary">{action}</dd>
              </div>
            ))}
          </dl>
          <Popover.Close className="sr-only">Close legend</Popover.Close>
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  );
}
