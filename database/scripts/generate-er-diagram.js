// Generates database/er-diagram.svg from the DATABASE.md §5.1 model (Person 4).
// Usage: node database/scripts/generate-er-diagram.js database/er-diagram.svg
// Then render the PNG with any headless Chromium, e.g.:
//   msedge --headless=new --window-size=1220,900 --screenshot=database/er-diagram.png file:///<abs>/database/er-diagram.svg
// Keep the column lists below in sync with DATABASE.md §4 whenever a migration changes the schema.
const fs = require('fs');
const out = process.argv[2];

const W = 320, HEAD = 30, ROW = 20, PAD = 10;
const tables = {
  USERS: { x: 40, y: 70, cols: [['PK', 'id', 'bigint'], ['', 'name', 'varchar(100)'], ['UK', 'email', 'varchar(254)'], ['', 'password_hash', 'varchar(100)'], ['', 'role', 'varchar(10)']] },
  BUILDINGS: { x: 450, y: 70, cols: [['PK', 'id', 'bigint'], ['UK', 'name', 'varchar(120)'], ['', 'description', 'varchar(500)'], ['', 'address', 'varchar(250)']] },
  ROUTE_HISTORY: { x: 860, y: 70, cols: [['PK', 'id', 'bigint'], ['FK', 'building_id', 'bigint'], ['FK', 'user_id', 'bigint (nullable)'], ['', 'source_node_id', 'bigint (no FK)'], ['', 'destination_node_id', 'bigint (no FK)'], ['', 'path_node_ids', 'bigint[]'], ['', 'algorithm', 'varchar(10)'], ['', 'distance_m', 'numeric(8,2)'], ['', 'was_reroute', 'boolean']] },
  FLOORS: { x: 450, y: 270, cols: [['PK', 'id', 'bigint'], ['FK', 'building_id', 'bigint'], ['UK', 'level', 'smallint'], ['', 'name', 'varchar(60)'], ['UK', 'short_label', 'varchar(3)'], ['', 'elevation_m', 'numeric(8,2)'], ['', 'width_m', 'numeric(8,2)'], ['', 'depth_m', 'numeric(8,2)']] },
  OBSTACLES: { x: 40, y: 330, cols: [['PK', 'id', 'bigint'], ['FK', 'edge_id', 'bigint'], ['', 'reason', 'varchar(200)'], ['FK', 'created_by', 'bigint'], ['', 'created_at', 'timestamptz'], ['FK', 'resolved_by', 'bigint'], ['', 'resolved_at', 'timestamptz']] },
  NAVIGATION_NODES: { x: 450, y: 540, cols: [['PK', 'id', 'bigint'], ['FK', 'building_id', 'bigint'], ['FK', 'floor_id', 'bigint'], ['UK', 'code', 'varchar(40)'], ['', 'name', 'varchar(120)'], ['', 'type', 'varchar(12)'], ['', 'x_m', 'numeric(8,2)'], ['', 'y_m', 'numeric(8,2)'], ['', 'selectable', 'boolean']] },
  NAVIGATION_EDGES: { x: 40, y: 580, cols: [['PK', 'id', 'bigint'], ['FK', 'building_id', 'bigint'], ['FK', 'source_node_id', 'bigint'], ['FK', 'target_node_id', 'bigint'], ['', 'type', 'varchar(10)'], ['', 'label', 'varchar(80)'], ['', 'distance_m', 'numeric(8,2)'], ['', 'bidirectional', 'boolean'], ['', 'accessible', 'boolean'], ['', 'available', 'boolean'], ['', 'blocked', 'boolean']] },
  LOCATIONS: { x: 860, y: 540, cols: [['PK', 'id', 'bigint'], ['FK', 'floor_id', 'bigint'], ['FK', 'node_id', 'bigint'], ['', 'name', 'varchar(120)'], ['UK', 'room_code', 'varchar(20)'], ['', 'type', 'varchar(10)'], ['', 'rect_x_m', 'numeric(8,2)'], ['', 'rect_y_m', 'numeric(8,2)'], ['', 'rect_width_m', 'numeric(8,2)'], ['', 'rect_depth_m', 'numeric(8,2)']] },
};
const h = (t) => HEAD + t.cols.length * ROW + PAD;
const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;');

let body = '';
for (const [name, t] of Object.entries(tables)) {
  body += `<g><rect x="${t.x}" y="${t.y}" width="${W}" height="${h(t)}" rx="6" class="box"/>`;
  body += `<path d="M${t.x} ${t.y + 6} a6 6 0 0 1 6 -6 h${W - 12} a6 6 0 0 1 6 6 v${HEAD - 6} h-${W} z" class="head"/>`;
  body += `<text x="${t.x + W / 2}" y="${t.y + 20}" class="title">${name.toLowerCase()}</text>`;
  t.cols.forEach(([key, col, type], i) => {
    const y = t.y + HEAD + 15 + i * ROW;
    if (key) body += `<text x="${t.x + 12}" y="${y}" class="key ${key}">${key}</text>`;
    body += `<text x="${t.x + 44}" y="${y}" class="col">${esc(col)}</text>`;
    body += `<text x="${t.x + W - 12}" y="${y}" class="type">${esc(type)}</text>`;
  });
  body += '</g>';
}

// Relationships: path, label position, label, end markers ("1" side first).
const rel = (d, lx, ly, label, a, ax, ay, b, bx, by, dashed) =>
  `<path d="${d}" class="rel${dashed ? ' optional' : ''}"/>` +
  `<text x="${lx}" y="${ly}" class="rlabel">${label}</text>` +
  `<text x="${ax}" y="${ay}" class="card">${a}</text><text x="${bx}" y="${by}" class="card">${b}</text>`;

const r = [
  rel('M610 188 V270', 618, 232, 'has', '1', 598, 204, 'N', 598, 264),
  rel('M770 120 H860', 784, 112, 'logged in', '1', 776, 136, 'N', 846, 136),
  rel('M200 70 V40 H1020 V70', 610, 34, 'requested (optional)', '0..1', 206, 62, 'N', 1026, 64, true),
  rel('M200 208 V330', 208, 272, 'blocked / resolved by', '1', 188, 224, 'N', 188, 324),
  rel('M610 468 V540', 618, 508, 'contains', '1', 598, 484, 'N', 598, 534),
  rel('M770 420 H1020 V540', 900, 412, 'contains', '1', 776, 436, 'N', 1026, 534),
  rel('M770 640 H860', 778, 632, 'routing node', '1', 776, 656, 'N', 846, 656),
  rel('M450 620 H360', 366, 612, 'source of', '1', 436, 612, 'N', 366, 636),
  rel('M450 680 H360', 366, 672, 'target of', '1', 436, 672, 'N', 366, 696),
  rel('M200 508 V580', 208, 548, 'closure history', '1', 188, 574, 'N', 188, 524),
];

const H = 900;
const svg = `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="1220" height="${H}" viewBox="0 0 1220 ${H}" font-family="Segoe UI, Helvetica, Arial, sans-serif">
<title>NEXUS database — entity relationship diagram (DATABASE.md §5.1)</title>
<style>
  .bg { fill: #ffffff; }
  .box { fill: #ffffff; stroke: #475569; stroke-width: 1.2; }
  .head { fill: #1e3a5f; }
  .title { fill: #ffffff; font-size: 14px; font-weight: 600; text-anchor: middle; }
  .col { fill: #0f172a; font-size: 12.5px; }
  .type { fill: #64748b; font-size: 11.5px; text-anchor: end; font-family: Consolas, Menlo, monospace; }
  .key { font-size: 10px; font-weight: 700; }
  .PK { fill: #b45309; } .FK { fill: #1d4ed8; } .UK { fill: #047857; }
  .rel { fill: none; stroke: #334155; stroke-width: 1.4; }
  .optional { stroke-dasharray: 5 4; }
  .rlabel { fill: #334155; font-size: 11.5px; font-style: italic; }
  .card { fill: #b91c1c; font-size: 11px; font-weight: 700; }
  .note { fill: #334155; font-size: 12px; }
</style>
<rect class="bg" width="1220" height="${H}"/>
${r.join('\n')}
${body}
<text x="450" y="812" class="note"><tspan class="key PK">PK</tspan> primary key · <tspan class="key FK">FK</tspan> foreign key · <tspan class="key UK">UK</tspan> part of a unique key · dashed = optional · 1 / N / 0..1 = cardinality</text>
<text x="450" y="834" class="note">Nodes and edges carry building_id so composite FKs keep every graph inside one building (DATABASE.md §5.2).</text>
<text x="450" y="856" class="note">Map tables also have version, created_at, updated_at; users has created_at, updated_at; route_history columns abridged (§4.8).</text>
<text x="450" y="878" class="note">Source of truth: docs/DATABASE.md §4–§5. Regenerate this file when a migration changes the schema.</text>
</svg>
`;
fs.writeFileSync(out, svg);
