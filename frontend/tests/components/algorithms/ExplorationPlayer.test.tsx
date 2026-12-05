import type { ReactElement } from "react";
import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, vi } from "vitest";
import {
  EXPLORATION_STEP_INTERVAL_MS,
  ExplorationPlayer,
  exploredAtStep,
  frontierAtStep,
} from "@/components/algorithms/ExplorationPlayer";
import { TooltipProvider } from "@/components/ui/Tooltip";

function renderPlayer(ui: ReactElement) {
  return render(ui, { wrapper: TooltipProvider });
}

describe("ExplorationPlayer", () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it("steps through explored nodes and restarts", async () => {
    const user = userEvent.setup();
    const steps: number[] = [];
    renderPlayer(<ExplorationPlayer stepCount={2} onStepChange={(s) => steps.push(s)} />);

    await user.click(screen.getByRole("button", { name: "Show next explored node" }));
    expect(screen.getByText("Step 1 of 2")).toBeInTheDocument();
    expect(steps.at(-1)).toBe(1);

    await user.click(screen.getByRole("button", { name: "Restart exploration" }));
    expect(screen.getByText("Step 0 of 2")).toBeInTheDocument();
    expect(steps.at(-1)).toBe(0);
  });

  it("autoplays once to the end and then stops", () => {
    vi.useFakeTimers();
    const steps: number[] = [];
    renderPlayer(<ExplorationPlayer stepCount={3} autoPlay onStepChange={(s) => steps.push(s)} />);
    expect(screen.getByRole("button", { name: "Pause exploration" })).toBeInTheDocument();

    act(() => {
      vi.advanceTimersByTime(EXPLORATION_STEP_INTERVAL_MS * 5);
    });
    expect(steps.at(-1)).toBe(3);
    expect(screen.getByRole("button", { name: "Play exploration" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Show next explored node" })).toBeDisabled();
  });

  it("resets when a new comparison changes the step count", async () => {
    const user = userEvent.setup();
    const { rerender } = renderPlayer(
      <ExplorationPlayer stepCount={2} onStepChange={() => undefined} />,
    );
    await user.click(screen.getByRole("button", { name: "Show next explored node" }));
    rerender(<ExplorationPlayer stepCount={5} onStepChange={() => undefined} />);
    expect(screen.getByText("Step 0 of 5")).toBeInTheDocument();
  });

  it("uses step-through only when reduced motion is requested", () => {
    renderPlayer(
      <ExplorationPlayer stepCount={1} autoPlay reducedMotion onStepChange={() => undefined} />,
    );
    expect(screen.queryByRole("button", { name: "Play exploration" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Pause exploration" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Show next explored node" })).toBeEnabled();
  });

  it("renders nothing without exploration data", () => {
    const { container } = renderPlayer(
      <ExplorationPlayer stepCount={0} onStepChange={() => undefined} />,
    );
    expect(container).toBeEmptyDOMElement();
  });

  it("slices an exploration order for a step", () => {
    expect(exploredAtStep([4, 5, 6], 2)).toEqual([4, 5]);
    expect(exploredAtStep([4], 9)).toEqual([4]);
    expect(exploredAtStep([4], -1)).toEqual([]);
  });

  it("derives the frontier from the discovery trace", () => {
    const discovered = [
      { nodeId: 1, step: 0 },
      { nodeId: 2, step: 1 },
      { nodeId: 4, step: 1 },
      { nodeId: 3, step: 2 },
    ];
    const explored = [1, 2, 3];
    expect(frontierAtStep(discovered, explored, 0)).toEqual([1]);
    expect(frontierAtStep(discovered, explored, 1)).toEqual([2, 4]);
    expect(frontierAtStep(discovered, explored, 2)).toEqual([4, 3]);
    expect(frontierAtStep(discovered, explored, 3)).toEqual([4]);
  });
});
