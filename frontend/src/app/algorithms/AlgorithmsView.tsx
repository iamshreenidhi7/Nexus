"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { Building2, Pencil, RotateCw } from "lucide-react";
import { AlgorithmResultPanel } from "@/components/algorithms/AlgorithmResultPanel";
import { ComparisonTable, type ComparisonEntry } from "@/components/algorithms/ComparisonTable";
import {
  ExplorationPlayer,
  exploredAtStep,
  frontierAtStep,
} from "@/components/algorithms/ExplorationPlayer";
import { ALGORITHM_LABEL } from "@/components/algorithms/algorithmMeta";
import { Banner } from "@/components/feedback/Banner";
import { EmptyState } from "@/components/feedback/EmptyState";
import { PageErrorState } from "@/components/feedback/PageErrorState";
import { FloorSelector } from "@/components/floor/FloorSelector";
import { AppShell } from "@/components/layout/AppShell";
import { PageShell } from "@/components/layout/PageShell";
import { FloorPlanMap } from "@/components/map2d/FloorPlanMap";
import { EndpointsBlock } from "@/components/navigation/EndpointsBlock";
import { MapStage } from "@/components/navigation/MapStage";
import { PreferenceToggles } from "@/components/navigation/PreferenceToggles";
import { Button } from "@/components/ui/Button";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { useActiveBuilding } from "@/hooks/useActiveBuilding";
import { useLiveBuildingMap } from "@/hooks/useLiveBuildingMap";
import { useCompare, type CompareState } from "@/hooks/useCompare";
import { MEDIA, useMediaQuery } from "@/hooks/useMediaQuery";
import { mapInsetsForLayout } from "@/lib/map/layoutInsets";
import { useReducedMotion } from "@/hooks/useReducedMotion";
import type { AlgorithmId, AlgorithmResult, BuildingMap, CompareResponse } from "@/lib/api/types";
import { defaultFloorId, resolveEndpoint, sortedFloors } from "@/state/endpoints";
import { useNavigateSession } from "@/state/NavigateSessionContext";
import { effectivePreferences } from "@/state/preferences";

/** PRD §6.4: a 2–3 sentence explanation of each algorithm. */
const EXPLANATIONS: readonly { id: AlgorithmId; title: string; text: string }[] = [
  {
    id: "DIJKSTRA",
    title: "How Dijkstra works",
    text: "Dijkstra grows outward from the start in order of distance, always expanding the closest point it hasn't finished yet. It is guaranteed to find the shortest route, but it searches in every direction, including away from the destination.",
  },
  {
    id: "ASTAR",
    title: "How A* works",
    text: "A* uses the same idea but adds an estimate of the straight-line distance still to go, so it searches towards the destination first. Because that estimate never overstates the real distance, it finds the same shortest route while usually exploring fewer points.",
  },
];

export const ALGORITHMS_MESSAGES = {
  beforeRun: "Pick a start and end, then run the comparison.",
  failed: "Couldn't run the comparison.",
} as const;

const SHOWN_OPTIONS = [
  { value: "ASTAR", label: "A*" },
  { value: "DIJKSTRA", label: "Dijkstra" },
] as const satisfies readonly { value: AlgorithmId; label: string }[];

function resultFor(
  response: CompareResponse | null,
  algorithm: AlgorithmId,
): AlgorithmResult | null {
  return response?.results.find((result) => result.algorithm === algorithm) ?? null;
}

function metricsOf(result: AlgorithmResult | null) {
  return result
    ? {
        distanceMeters: result.distanceMeters,
        exploredNodeCount: result.exploredNodeCount,
        pathEdgeCount: result.pathEdgeCount,
        averageExecutionTimeMicros: result.averageExecutionTimeMicros,
      }
    : null;
}

function currentResponse(state: CompareState): CompareResponse | null {
  if (state.status === "success") return state.response;
  if (state.status === "loading") return state.previous;
  return null;
}

/** `/algorithms` — journey J6 (PRD §6.4, DESIGN.md §10.3, §12.4, IMPLEMENTATION_PLAN Phase 18). */
export function AlgorithmsView() {
  const session = useNavigateSession();
  const active = useActiveBuilding(session.buildingId);
  const map = useLiveBuildingMap(active.buildingId);

  if (active.noBuildings) {
    return (
      <PageShell width="landing">
        <EmptyState icon={Building2} headingLevel={1} title="No buildings are available yet." />
      </PageShell>
    );
  }
  if (active.status === "error" || map.error?.code === "NOT_FOUND") {
    return (
      <PageShell width="landing">
        {map.error?.code === "NOT_FOUND" ? (
          <EmptyState
            icon={Building2}
            headingLevel={1}
            title="We couldn't find that building."
            action={
              <Button asChild variant="secondary">
                <Link href="/">Choose a building</Link>
              </Button>
            }
          />
        ) : (
          <PageErrorState title="Couldn't load the buildings." onRetry={active.retry} />
        )}
      </PageShell>
    );
  }
  return (
    <AlgorithmsWorkspace
      mapData={map.data}
      mapFailed={map.status === "error" && map.data === null}
      onRetryMap={map.retry}
    />
  );
}

interface WorkspaceProps {
  readonly mapData: BuildingMap | null;
  readonly mapFailed: boolean;
  readonly onRetryMap: () => void;
}

function AlgorithmsWorkspace({ mapData, mapFailed, onRetryMap }: WorkspaceProps) {
  const session = useNavigateSession();
  const compare = useCompare();
  const isDesktop = useMediaQuery(MEDIA.md);
  const isWide = useMediaQuery(MEDIA.xl);
  const reducedMotion = useReducedMotion();
  const [step, setStep] = useState(0);
  const [shown, setShown] = useState<AlgorithmId>("ASTAR");
  const [mobileCardOpen, setMobileCardOpen] = useState(true);
  const [resultsOpen, setResultsOpen] = useState(true);

  const floors = useMemo(() => sortedFloors(mapData?.floors ?? []), [mapData]);
  const from = mapData ? resolveEndpoint(session.from, mapData) : null;
  const to = mapData ? resolveEndpoint(session.to, mapData) : null;
  const floorId = defaultFloorId(floors, session.floorId, from);
  const buildingId = mapData?.building.id ?? null;
  const isRunning = compare.state.status === "loading";
  const response = currentResponse(compare.state);
  const aStar = resultFor(response, "ASTAR");
  const dijkstra = resultFor(response, "DIJKSTRA");
  const stepCount = Math.max(
    aStar?.exploredNodeIds.length ?? 0,
    dijkstra?.exploredNodeIds.length ?? 0,
  );
  // DESIGN.md §9.7: the final paths draw once exploration has finished.
  const explorationDone = response !== null && step >= stepCount;
  const shownResult = shown === "ASTAR" ? aStar : dijkstra;

  function run() {
    if (!from || !to || buildingId === null) return;
    setStep(0);
    setMobileCardOpen(false);
    setResultsOpen(true);
    compare.run({
      buildingId,
      sourceNodeId: from.nodeId,
      destinationNodeId: to.nodeId,
      preferences: effectivePreferences(session.preferences),
    });
  }

  const pathOf = (result: AlgorithmResult | null) =>
    result && result.status === "FOUND"
      ? { nodeIds: result.nodeIds, edgeIds: result.edgeIds }
      : null;

  const planner = (
    <div className="flex min-h-full flex-col">
      <div className="flex flex-1 flex-col gap-6 p-4">
        <section aria-labelledby="compare-heading" className="flex flex-col gap-3">
          <h2 id="compare-heading" className="text-overline text-fg-secondary uppercase">
            Compare
          </h2>
          <EndpointsBlock
            buildingId={buildingId}
            from={from}
            to={to}
            locations={mapData?.locations ?? []}
            floors={floors}
            disabled={mapData === null}
            onSelectLocation={(role, locationId) =>
              session.update({ [role]: { kind: "location", id: locationId } })
            }
            onClear={(role) => session.update({ [role]: null })}
            onSwap={session.swapEndpoints}
          />
        </section>
        <PreferenceToggles
          preferences={session.preferences}
          onChange={session.setPreferences}
          disabled={mapData === null}
        />
        <section aria-label="About the algorithms" className="flex flex-col gap-2">
          {EXPLANATIONS.map((item) => (
            <details key={item.id} className="group rounded-md border border-line-subtle">
              <summary className="flex min-h-touch cursor-pointer items-center px-3 text-small font-medium text-fg-primary">
                {item.title}
              </summary>
              <p className="px-3 pb-3 text-small text-fg-secondary">{item.text}</p>
            </details>
          ))}
        </section>
      </div>
      <div className="sticky bottom-0 flex flex-col gap-2 border-t border-line-subtle bg-surface-raised p-4">
        <Button
          variant="primary"
          size="lg"
          fullWidth
          loading={isRunning}
          disabled={mapData === null || !from || !to || isRunning}
          onClick={run}
        >
          Run comparison
        </Button>
        {!from || !to ? (
          <p className="text-caption text-fg-secondary">{ALGORITHMS_MESSAGES.beforeRun}</p>
        ) : null}
      </div>
    </div>
  );

  const entries: readonly [ComparisonEntry, ComparisonEntry] | null =
    aStar && dijkstra
      ? [
          {
            algorithm: "ASTAR",
            metrics: metricsOf(aStar) ?? metricsOfZero,
            found: aStar.status === "FOUND",
          },
          {
            algorithm: "DIJKSTRA",
            metrics: metricsOf(dijkstra) ?? metricsOfZero,
            found: dijkstra.status === "FOUND",
          },
        ]
      : null;

  const results = (
    <div className="flex flex-col gap-4">
      {compare.state.status === "error" ? (
        <Banner
          tone="danger"
          live="alert"
          action={
            <Button
              size="sm"
              variant="secondary"
              leadingIcon={<RotateCw className="size-icon-sm" />}
              onClick={compare.retry}
            >
              Retry
            </Button>
          }
        >
          {compare.state.error.isServerUnreachable
            ? compare.state.error.message
            : ALGORITHMS_MESSAGES.failed}
        </Banner>
      ) : null}
      {response === null && compare.state.status !== "loading" ? (
        <p className="text-small text-fg-secondary">{ALGORITHMS_MESSAGES.beforeRun}</p>
      ) : null}
      {response ? (
        <ExplorationPlayer
          stepCount={stepCount}
          onStepChange={setStep}
          autoPlay
          reducedMotion={reducedMotion}
        />
      ) : null}
      {(["ASTAR", "DIJKSTRA"] as const).map((algorithm) => {
        const result = algorithm === "ASTAR" ? aStar : dijkstra;
        const other = algorithm === "ASTAR" ? dijkstra : aStar;
        return (
          <AlgorithmResultPanel
            key={algorithm}
            algorithm={algorithm}
            metrics={metricsOf(result)}
            comparisonMetrics={metricsOf(other)}
            noRouteReason={result?.status === "NO_ROUTE" ? result.reason : null}
            runs={response?.runs ?? 5}
            isLoading={isRunning}
          />
        );
      })}
      {entries && response ? (
        <ComparisonTable
          entries={entries}
          sameDistance={response.sameDistance}
          runs={response.runs}
        />
      ) : null}
    </div>
  );

  const overlays = (
    <>
      <div className="absolute top-3 right-3 flex flex-col items-end gap-3">
        {response ? (
          <div className="rounded-md surface-map-overlay">
            <SegmentedControl
              label="Exploration shown"
              size="sm"
              options={SHOWN_OPTIONS}
              value={shown}
              onValueChange={setShown}
            />
          </div>
        ) : null}
        {floors.length > 1 ? (
          <FloorSelector
            floors={floors.map((floor) => ({
              id: floor.id,
              level: floor.level,
              shortLabel: floor.shortLabel,
              name: floor.name,
            }))}
            selectedFloorId={floorId}
            onSelect={(id) => session.update({ floorId: id })}
          />
        ) : null}
      </div>
    </>
  );

  const mapElement =
    mapData && floorId !== null ? (
      <FloorPlanMap
        building={mapData.building}
        floors={mapData.floors}
        nodes={mapData.nodes}
        edges={mapData.edges}
        locations={mapData.locations}
        selectedFloorId={floorId}
        layers={{ graph: true }}
        route={explorationDone ? pathOf(aStar) : null}
        comparisonRoute={explorationDone ? pathOf(dijkstra) : null}
        exploration={
          shownResult && !explorationDone
            ? {
                visitedNodeIds: exploredAtStep(shownResult.exploredNodeIds, step),
                frontierNodeIds: frontierAtStep(
                  shownResult.discoveredNodes,
                  shownResult.exploredNodeIds,
                  step,
                ),
              }
            : null
        }
        onFloorChange={(id) => session.update({ floorId: id })}
        overlays={overlays}
        // Frame the paths in the part of the map not covered by the results drawer or sheet.
        fitInsets={mapInsetsForLayout({ isDesktop, isWide, detailOpen: resultsOpen })}
        className="size-full"
      />
    ) : null;

  const mobileCard = mobileCardOpen ? (
    <div className="max-h-[calc(100dvh-var(--spacing-topbar)-var(--spacing-sheet-peek)-var(--spacing-4))] overflow-y-auto rounded-lg border border-line-strong bg-surface-raised shadow-level-4">
      {planner}
    </div>
  ) : (
    <button
      type="button"
      onClick={() => setMobileCardOpen(true)}
      className="flex min-h-touch w-full items-center gap-2 rounded-lg border border-line-strong bg-surface-raised px-4 py-2 text-left shadow-level-3"
    >
      <span className="min-w-0 flex-1 truncate text-small text-fg-primary">
        {from?.label ?? "Choose a start"} → {to?.label ?? "Choose an end"}
      </span>
      <Pencil aria-hidden="true" className="size-icon-sm shrink-0 text-fg-secondary" />
      <span className="sr-only">Edit comparison</span>
    </button>
  );

  return (
    <AppShell
      label="Algorithms"
      left={isDesktop ? planner : null}
      map={
        <MapStage status={mapFailed ? "error" : mapData ? "ready" : "loading"} onRetry={onRetryMap}>
          {mapElement}
        </MapStage>
      }
      right={isDesktop ? <div className="p-4">{results}</div> : null}
      rightLabel="Results"
      rightOpen={resultsOpen}
      onRightOpenChange={setResultsOpen}
      mobileTop={isDesktop ? null : mobileCard}
      mobileSheet={isDesktop ? null : results}
      mobileSheetLabel={`Results: ${ALGORITHM_LABEL.ASTAR} and ${ALGORITHM_LABEL.DIJKSTRA}`}
    />
  );
}

const metricsOfZero = {
  distanceMeters: 0,
  exploredNodeCount: 0,
  pathEdgeCount: 0,
  averageExecutionTimeMicros: 0,
};
