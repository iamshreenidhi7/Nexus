"use client";

import { Pause, Play, RotateCcw, StepForward } from "lucide-react";
import { useEffect, useState } from "react";
import { IconButton } from "@/components/ui/IconButton";
import { cn } from "@/lib/cn";

export interface ExplorationPlayerProps {
  /**
   * Number of animation steps — the longest exploration order being shown. Both result
   * panels read the same step so they stay synchronised (DESIGN.md §9.7).
   */
  readonly stepCount: number;
  readonly onStepChange: (step: number) => void;
  /** Start playing once when a new comparison arrives. Ignored under reduced motion. */
  readonly autoPlay?: boolean;
  /** Under reduced motion only step-through is offered (DESIGN.md §9.2). */
  readonly reducedMotion?: boolean;
  readonly className?: string;
}

export const EXPLORATION_STEP_INTERVAL_MS = 150;

interface PlayerState {
  readonly stepCount: number;
  readonly step: number;
  readonly isPlaying: boolean;
}

/** The explored-node prefix visible at `step` for one algorithm's exploration order. */
export function exploredAtStep(
  exploredNodeIds: readonly number[],
  step: number,
): readonly number[] {
  return exploredNodeIds.slice(0, Math.max(0, step));
}

/**
 * The search frontier at `step`: nodes the algorithm had reached (N3 `discoveredNodes`, step
 * ≤ `step`) but not yet explored. Reads the server's trace; computes no route.
 */
export function frontierAtStep(
  discoveredNodes: readonly { readonly nodeId: number; readonly step: number }[],
  exploredNodeIds: readonly number[],
  step: number,
): readonly number[] {
  const explored = new Set(exploredAtStep(exploredNodeIds, step));
  return discoveredNodes
    .filter((discovery) => discovery.step <= step && !explored.has(discovery.nodeId))
    .map((discovery) => discovery.nodeId);
}

/** Play/Pause/Restart controls for the explored-node overlay on the Algorithms map. */
export function ExplorationPlayer({
  stepCount,
  onStepChange,
  autoPlay = false,
  reducedMotion = false,
  className,
}: ExplorationPlayerProps) {
  const [state, setState] = useState<PlayerState>(() => ({
    stepCount,
    step: 0,
    isPlaying: autoPlay,
  }));

  // A new comparison resets playback (adjusting state during render, not in an effect).
  let current = state;
  if (state.stepCount !== stepCount) {
    current = { stepCount, step: 0, isPlaying: autoPlay };
    setState(current);
  }

  const { step } = current;
  const isComplete = step >= stepCount;
  const isPlaying = current.isPlaying && !isComplete && !reducedMotion;

  useEffect(() => {
    onStepChange(step);
  }, [onStepChange, step]);

  useEffect(() => {
    if (!isPlaying) {
      return undefined;
    }
    const interval = window.setInterval(() => {
      setState((previous) => {
        const next = Math.min(previous.step + 1, previous.stepCount);
        return { ...previous, step: next, isPlaying: next < previous.stepCount };
      });
    }, EXPLORATION_STEP_INTERVAL_MS);
    return () => window.clearInterval(interval);
  }, [isPlaying]);

  if (stepCount === 0) {
    return null;
  }

  function restart() {
    setState((previous) => ({ ...previous, step: 0, isPlaying: false }));
  }

  function playOrPause() {
    setState((previous) =>
      previous.step >= previous.stepCount
        ? { ...previous, step: 0, isPlaying: true }
        : { ...previous, isPlaying: !isPlaying },
    );
  }

  function stepForward() {
    setState((previous) => ({
      ...previous,
      step: Math.min(previous.step + 1, previous.stepCount),
      isPlaying: false,
    }));
  }

  return (
    <div
      role="group"
      aria-label="Exploration playback"
      className={cn("surface-map-overlay flex items-center gap-2 rounded-md p-2", className)}
    >
      {!reducedMotion ? (
        <IconButton
          label={isPlaying ? "Pause exploration" : "Play exploration"}
          icon={isPlaying ? <Pause /> : <Play />}
          onClick={playOrPause}
        />
      ) : null}
      <IconButton
        label="Show next explored node"
        icon={<StepForward />}
        onClick={stepForward}
        disabled={isComplete}
      />
      <IconButton
        label="Restart exploration"
        icon={<RotateCcw />}
        onClick={restart}
        disabled={step === 0}
      />
      <span
        className="ml-1 text-caption text-fg-secondary figures-tabular"
        // Announcing every autoplay tick would flood screen readers; step-through is announced.
        aria-live={isPlaying ? "off" : "polite"}
      >
        Step {step} of {stepCount}
      </span>
    </div>
  );
}
