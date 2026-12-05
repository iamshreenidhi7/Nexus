/**
 * IMPLEMENTATION_PLAN T2.6 / IC4: the hand-written contract stub in `src/lib/api/types.ts` must
 * agree with the types generated from `docs/openapi.json` (`npm run api:generate`).
 *
 * The checks run at compile time (`npm run typecheck`); the runtime test only keeps vitest happy.
 * Every pair must have the same field names in both directions and the same scalar/enum types.
 * Response pairs (`Exact`) must also agree on which fields are optional and which may be `null`;
 * the backend's OpenApiConfiguration marks these from API.md §6. Request pairs (`Agrees`) ignore
 * `null` and optionality, because the stub sends explicit `null`s where the spec only says optional.
 * Nested objects and arrays are covered by their own pair.
 */
import type { components } from "@/lib/api/generated/schema";
import type * as Stub from "@/lib/api/types";

type S = components["schemas"];

type Scalar<T> = T extends string | number | boolean ? T : never;
type ValueKind<T> = [Scalar<NonNullable<T>>] extends [never] ? "object" : Scalar<NonNullable<T>>;
type IsNullable<T> = null extends T ? "nullable" : "non-null";
type IsOptional<T, K extends keyof T> = object extends Pick<T, K> ? "optional" : "required";

type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false;

type SameKeys<A, B> = [Exclude<keyof A, keyof B>, Exclude<keyof B, keyof A>] extends [never, never]
  ? true
  : { onlyInStub: Exclude<keyof A, keyof B>; onlyInGenerated: Exclude<keyof B, keyof A> };

type LooseMismatches<A, B> = {
  [K in keyof A & keyof B]: Same<ValueKind<A[K]>, ValueKind<B[K]>> extends true ? never : K;
}[keyof A & keyof B];

type ExactMismatches<A, B> = {
  [K in keyof A & keyof B]: Same<
    [ValueKind<A[K]>, IsNullable<A[K]>, IsOptional<A, K>],
    [ValueKind<B[K]>, IsNullable<B[K]>, IsOptional<B, K>]
  > extends true
    ? never
    : K;
}[keyof A & keyof B];

type Check<A, B, Mismatches> =
  SameKeys<A, B> extends true
    ? [Mismatches] extends [never]
      ? true
      : { mismatchedFields: Mismatches }
    : SameKeys<A, B>;

/** Request pairs: same names and value types. */
type Agrees<A, B> = Check<A, B, LooseMismatches<A, B>>;
/** Response pairs: same names, value types, optionality and nullability. */
type Exact<A, B> = Check<A, B, ExactMismatches<A, B>>;

/** Compiles only when `T` is exactly `true`; a mismatch shows the offending fields. */
function expectAgreement<T extends true>(): T | undefined {
  return undefined;
}

// Shared objects (API.md §6.0)
expectAgreement<Exact<Stub.User, S["UserResponse"]>>();
expectAgreement<Exact<Stub.Building, S["BuildingResponse"]>>();
expectAgreement<Exact<Stub.Floor, S["FloorResponse"]>>();
expectAgreement<Exact<Stub.Node, S["NodeResponse"]>>();
expectAgreement<Exact<Stub.Edge, S["EdgeResponse"]>>();
expectAgreement<Exact<Stub.Location, S["LocationResponse"]>>();
expectAgreement<Exact<Stub.Location["rect"], S["RectResponse"]>>();
expectAgreement<Exact<Stub.Preferences, S["PreferencesResponse"]>>();

// Public reads (§6.2)
expectAgreement<Exact<Stub.BuildingListResponse, S["ItemsResponseBuildingResponse"]>>();
expectAgreement<Exact<Stub.BuildingMap, S["BuildingMapResponse"]>>();
expectAgreement<Exact<Stub.SearchResult, S["SearchResultResponse"]>>();
expectAgreement<Exact<Stub.SearchResponse, S["ItemsResponseSearchResultResponse"]>>();

// Navigation (§6.3)
expectAgreement<Exact<Stub.AlgorithmInfo, S["AlgorithmInfoResponse"]>>();
expectAgreement<Exact<Stub.AlgorithmListResponse, S["ItemsResponseAlgorithmInfoResponse"]>>();
expectAgreement<Agrees<Stub.RouteRequest, S["RouteRequest"]>>();
expectAgreement<Agrees<Stub.Preferences, S["PreferencesRequest"]>>();
expectAgreement<Exact<Stub.RouteResponse, S["RouteResponse"]>>();
expectAgreement<Exact<Stub.Instruction, S["InstructionResponse"]>>();
expectAgreement<Agrees<Stub.CompareRequest, S["CompareRequest"]>>();
expectAgreement<Exact<Stub.AlgorithmResult, S["AlgorithmResultResponse"]>>();
expectAgreement<Exact<Stub.CompareResponse, S["CompareResponse"]>>();

// Auth (§6.1)
expectAgreement<Agrees<Stub.RegisterRequest, S["RegisterRequest"]>>();
expectAgreement<Agrees<Stub.LoginRequest, S["LoginRequest"]>>();

// Admin entities and inputs (§6.4)
expectAgreement<Exact<Stub.AdminBuilding, S["AdminBuildingResponse"]>>();
expectAgreement<Exact<Stub.AdminFloor, S["AdminFloorResponse"]>>();
expectAgreement<Exact<Stub.AdminNode, S["AdminNodeResponse"]>>();
expectAgreement<Exact<Stub.AdminLocation, S["AdminLocationResponse"]>>();
expectAgreement<Exact<Stub.AdminEdge, S["AdminEdgeResponse"]>>();
expectAgreement<Exact<Stub.ListResponse<Stub.AdminNode>, S["ListResponseAdminNodeResponse"]>>();
expectAgreement<Agrees<Stub.BuildingInput, S["BuildingCreateRequest"]>>();
expectAgreement<Agrees<Stub.BuildingInput & { version: number }, S["BuildingUpdateRequest"]>>();
expectAgreement<Agrees<Stub.FloorInput, S["FloorCreateRequest"]>>();
expectAgreement<
  Agrees<Omit<Stub.FloorInput, "buildingId"> & { version: number }, S["FloorUpdateRequest"]>
>();
expectAgreement<Agrees<Stub.LocationInput, S["LocationCreateRequest"]>>();
expectAgreement<Agrees<Stub.LocationInput & { version: number }, S["LocationUpdateRequest"]>>();
expectAgreement<Agrees<Stub.NodeInput, S["NodeCreateRequest"]>>();
expectAgreement<Agrees<Stub.NodeInput & { version: number }, S["NodeUpdateRequest"]>>();
expectAgreement<Agrees<Stub.EdgeInput, S["EdgeCreateRequest"]>>();
expectAgreement<Agrees<Stub.EdgeInput & { version: number }, S["EdgeUpdateRequest"]>>();

// Closures (§6.5)
expectAgreement<Exact<Stub.ActorRef, S["ActorRef"]>>();
expectAgreement<Exact<Stub.EdgeClosureResponse, S["EdgeClosureResponse"]>>();
expectAgreement<Exact<Stub.EdgeResponse, S["EdgeStatusResponse"]>>();
expectAgreement<Exact<Stub.ClosuresResponse, S["ClosuresResponse"]>>();
expectAgreement<Exact<Stub.ClosuresResponse["blockedEdges"][number], S["BlockedEdge"]>>();
expectAgreement<Exact<Stub.ObstacleRecord, S["ObstacleResponse"]>>();

describe("generated OpenAPI types", () => {
  it("agree with the contract stub (checked by the type checker)", () => {
    expect(expectAgreement<true>()).toBeUndefined();
  });
});
