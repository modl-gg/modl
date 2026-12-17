export const LIGHT_SCALE = 16;
const INITIAL_VERTEX_CAPACITY = 4096;
const POSITION_COMPONENTS = 3;
const UV_COMPONENTS = 2;
const COLOR_COMPONENTS = 4;
const LIGHT_COMPONENTS = 4;
const QUAD_VERTICES = 4;
const QUAD_INDICES = 6;
const CHANNEL_MAX = 255;

export interface LayerMesh {
  readonly positions: Float32Array;
  readonly uvs: Float32Array;
  readonly colors: Uint8Array;
  readonly lights: Uint8Array;
  readonly indices: Uint32Array;
  readonly quadCount: number;
}

export interface QuadVertex {
  x: number;
  y: number;
  z: number;
  u: number;
  v: number;
  r: number;
  g: number;
  b: number;
  sky: number;
  block: number;
  ao: number;
}

function grow<T extends Float32Array | Uint8Array>(array: T, needed: number, create: (length: number) => T): T {
  if (needed <= array.length) return array;
  const next = create(Math.max(needed, array.length * 2));
  next.set(array);
  return next;
}

export class MeshBuilder {
  private positions = new Float32Array(INITIAL_VERTEX_CAPACITY * POSITION_COMPONENTS);
  private uvs = new Float32Array(INITIAL_VERTEX_CAPACITY * UV_COMPONENTS);
  private colors = new Uint8Array(INITIAL_VERTEX_CAPACITY * COLOR_COMPONENTS);
  private lights = new Uint8Array(INITIAL_VERTEX_CAPACITY * LIGHT_COMPONENTS);
  private vertices = 0;

  get quadCount(): number {
    return this.vertices / QUAD_VERTICES;
  }

  reset(): void {
    this.vertices = 0;
  }

  addQuad(corners: readonly QuadVertex[], animationSlot: number): void {
    const base = this.vertices;
    const needed = base + QUAD_VERTICES;
    this.positions = grow(this.positions, needed * POSITION_COMPONENTS, (length) => new Float32Array(length));
    this.uvs = grow(this.uvs, needed * UV_COMPONENTS, (length) => new Float32Array(length));
    this.colors = grow(this.colors, needed * COLOR_COMPONENTS, (length) => new Uint8Array(length));
    this.lights = grow(this.lights, needed * LIGHT_COMPONENTS, (length) => new Uint8Array(length));
    const ao0 = corners[0]?.ao ?? 1;
    const ao1 = corners[1]?.ao ?? 1;
    const ao2 = corners[2]?.ao ?? 1;
    const ao3 = corners[3]?.ao ?? 1;
    const rotate = ao0 + ao2 < ao1 + ao3;
    for (let index = 0; index < QUAD_VERTICES; index++) {
      const vertex = corners[rotate ? (index + 1) % QUAD_VERTICES : index];
      if (vertex === undefined) continue;
      const at = base + index;
      const position = at * POSITION_COMPONENTS;
      const uv = at * UV_COMPONENTS;
      const color = at * COLOR_COMPONENTS;
      const light = at * LIGHT_COMPONENTS;
      this.positions[position] = vertex.x;
      this.positions[position + 1] = vertex.y;
      this.positions[position + 2] = vertex.z;
      this.uvs[uv] = vertex.u;
      this.uvs[uv + 1] = vertex.v;
      this.colors[color] = Math.round(Math.min(1, vertex.r * vertex.ao) * CHANNEL_MAX);
      this.colors[color + 1] = Math.round(Math.min(1, vertex.g * vertex.ao) * CHANNEL_MAX);
      this.colors[color + 2] = Math.round(Math.min(1, vertex.b * vertex.ao) * CHANNEL_MAX);
      this.colors[color + 3] = CHANNEL_MAX;
      this.lights[light] = vertex.sky;
      this.lights[light + 1] = vertex.block;
      this.lights[light + 2] = animationSlot & 0xff;
      this.lights[light + 3] = animationSlot >> 8;
    }
    this.vertices = needed;
  }

  build(): LayerMesh {
    const quads = this.vertices / QUAD_VERTICES;
    const indices = new Uint32Array(quads * QUAD_INDICES);
    for (let quad = 0; quad < quads; quad++) {
      const vertex = quad * QUAD_VERTICES;
      indices.set([vertex, vertex + 1, vertex + 2, vertex, vertex + 2, vertex + 3], quad * QUAD_INDICES);
    }
    return {
      positions: this.positions.slice(0, this.vertices * POSITION_COMPONENTS),
      uvs: this.uvs.slice(0, this.vertices * UV_COMPONENTS),
      colors: this.colors.slice(0, this.vertices * COLOR_COMPONENTS),
      lights: this.lights.slice(0, this.vertices * LIGHT_COMPONENTS),
      indices,
      quadCount: quads,
    };
  }
}
