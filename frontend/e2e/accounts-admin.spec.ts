import { expect, test } from "@playwright/test";
import {
  ADMIN,
  HAS_ADMIN,
  adminApi,
  expectNoSeriousA11yViolations,
  onCleanup,
  runCleanup,
  seedMap,
} from "./support/fixtures";

test.afterEach(runCleanup);

test.describe("accounts", () => {
  test("register → logged in → not allowed into Admin → log out", async ({ page }) => {
    const email = `e2e-${Date.now()}@example.test`;
    await page.goto("/login?mode=register&next=/explore");
    await page.getByLabel("Name").fill("E2E Visitor");
    await page.getByLabel("Email").fill(email);
    await page.getByLabel("Password", { exact: true }).fill("test-password-123");
    await page.getByLabel("Confirm password").fill("test-password-123");
    await page.getByRole("button", { name: "Create account" }).click();
    await expect(page).toHaveURL(/\/explore/);
    await expect(page.getByRole("button", { name: /E2E Visitor/ })).toBeVisible();

    await page.goto("/admin");
    await expect(
      page.getByRole("heading", { name: "You don't have access to this page." }),
    ).toBeVisible();

    await page.getByRole("button", { name: /E2E Visitor/ }).click();
    await page.getByRole("menuitem", { name: "Log out" }).click();
    // Logging out of Admin goes home, not to the login page.
    await expect(page).toHaveURL(/localhost:\d+\/$/);
    await expect(page.getByRole("link", { name: "Log in" })).toBeVisible();
  });

  test("a wrong password shows the same message as an unknown email", async ({ page }) => {
    await page.goto("/login");
    await page.getByLabel("Email").fill("nobody@example.test");
    await page.getByLabel("Password").fill("wrong-password");
    await page.getByRole("button", { name: "Log in" }).click();
    await expect(page.getByText("Email or password is incorrect.")).toBeVisible();
  });
});

test.describe("J5 — admin adds a room and it becomes routable (SC-8)", () => {
  test.skip(!HAS_ADMIN, "needs E2E_ADMIN_EMAIL and E2E_ADMIN_PASSWORD");

  test("admin logs in, sees closures, adds a node through the form; the new room is searchable and routable", async ({
    page,
    request,
  }) => {
    const map = await seedMap(request);
    const admin = await adminApi();
    const floor = [...map.floors].sort((a, b) => a.level - b.level)[1] ?? map.floors[0];
    if (!floor) throw new Error("seed building has no floors");
    const code = `E2E_${Date.now().toString(36).toUpperCase()}`;
    {
      await page.goto("/login?next=/admin");
      await page.getByLabel("Email").fill(ADMIN.email);
      await page.getByLabel("Password").fill(ADMIN.password);
      await page.getByRole("button", { name: "Log in" }).click();
      await expect(page.getByRole("heading", { name: "Current closures" })).toBeVisible();
      await expectNoSeriousA11yViolations(page);

      // Add a node through the Graph tab's form.
      await page.goto(`/admin?tab=graph&building=${map.building.id}`);
      await page.getByRole("button", { name: "Add node" }).click();
      await page.getByLabel("Code").fill(code);
      await page.getByLabel("Type").selectOption("ROOM_DOOR");
      const floorPicker = page.getByRole("combobox", { name: "Floor", exact: true }).last();
      await floorPicker.click();
      await floorPicker.fill(floor.name);
      await page
        .getByRole("option", { name: new RegExp(floor.name) })
        .first()
        .click();
      await page.getByLabel("X", { exact: true }).fill("30");
      await page.getByLabel("Y", { exact: true }).fill("3");
      const saved = page.waitForResponse(
        (response) =>
          response.url().endsWith("/api/admin/nodes") && response.request().method() === "POST",
      );
      await page.getByRole("button", { name: "Save node" }).click();
      const node = await (await saved).json();
      // Clean-up runs last-in-first-out: location, then edge, then node.
      onCleanup(() => admin.remove("nodes", node.id));
      await expect(page.getByText("Node saved.", { exact: true })).toBeVisible();

      // Connect it and give it a room (API: the forms are covered by unit tests).
      const neighbour = map.nodes.find(
        (candidate) => candidate.floorId === floor.id && candidate.id !== node.id,
      );
      if (!neighbour) throw new Error("no neighbour node on the floor");
      const distance = Math.ceil(Math.hypot(neighbour.x - 30, neighbour.y - 3) * 100) / 100 + 1;
      const edge = await admin.create("edges", {
        sourceNodeId: neighbour.id,
        targetNodeId: node.id,
        type: "DOOR",
        label: null,
        distanceMeters: distance,
        bidirectional: true,
        accessible: true,
      });
      onCleanup(() => admin.remove("edges", edge.id));
      const location = await admin.create("locations", {
        floorId: floor.id,
        nodeId: node.id,
        name: `E2E Room ${code}`,
        roomCode: null,
        type: "ROOM",
        description: null,
        rect: { x: 28, y: 1, width: 4, depth: 3 },
      });
      onCleanup(() => admin.remove("locations", location.id));

      // The new room is searchable and routable from the entrance.
      await page.goto(`/navigate?building=${map.building.id}`);
      const to = page.getByRole("combobox", { name: "To", exact: true });
      await to.click();
      await to.fill(code);
      await page.getByRole("option", { name: new RegExp(`E2E Room ${code}`) }).click();
      const fromField = page.getByRole("combobox", { name: "From", exact: true });
      await fromField.click();
      await page
        .getByRole("option", { name: /Main Entrance/ })
        .first()
        .click();
      await page.getByRole("button", { name: "Get route" }).click();
      await expect(page.getByRole("list", { name: "Directions" })).toContainText(
        `E2E Room ${code}`,
      );
    }
  });
});
