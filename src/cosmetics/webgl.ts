import type { Texture } from "./texture";
import { SCREEN_STRIDE } from "./view";
import { SOLID } from "./rasterizer";

const VERTEX = `
attribute vec4 place;
attribute vec3 look;
varying vec2 uv;
varying float light;
void main() {
  gl_Position = place;
  uv = look.xy;
  light = look.z;
}`;

const FRAGMENT = `
precision mediump float;
uniform sampler2D picture;
uniform bool glass;
varying vec2 uv;
varying float light;
void main() {
  vec4 colour = texture2D(picture, uv);
  bool solid = colour.a >= ${SOLID};
  if (colour.a < 0.03 || solid == glass) discard;
  float alpha = solid ? 1.0 : colour.a;
  gl_FragColor = vec4(min(colour.rgb * light, 1.0) * alpha, alpha);
}`;

export interface Drawn {
  screen: Float32Array;
  texture: Texture;
  glass: boolean;
}

/**
 * The one graphics context all previews share. A window only gets a few of them, and each costs
 * memory, so the previews copy their picture out of this one instead of having their own.
 */
class Graphics {
  readonly canvas = document.createElement("canvas");
  private readonly gl: WebGLRenderingContext;
  private readonly glass: WebGLUniformLocation | null;
  private readonly textures = new Map<Texture, WebGLTexture>();
  lost = false;

  constructor() {
    const gl = this.canvas.getContext("webgl", {
      alpha: true,
      // Pictures are drawn larger and made smaller instead. This kind of smoothing reads a little
      // past the edge of a side and brings in the pixels next to it.
      antialias: false,
      depth: true,
      premultipliedAlpha: true,
      powerPreference: "low-power",
    });
    if (!gl) throw new Error("No graphics");
    this.gl = gl;
    this.canvas.addEventListener("webglcontextlost", () => {
      this.lost = true;
    });
    const program = gl.createProgram()!;
    for (const [type, source] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, FRAGMENT]] as const) {
      const shader = gl.createShader(type)!;
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      gl.attachShader(program, shader);
    }
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error("No graphics");
    gl.useProgram(program);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
    const bytes = Float32Array.BYTES_PER_ELEMENT;
    const [place, look] = [gl.getAttribLocation(program, "place"), gl.getAttribLocation(program, "look")];
    gl.enableVertexAttribArray(place);
    gl.enableVertexAttribArray(look);
    gl.vertexAttribPointer(place, 4, gl.FLOAT, false, SCREEN_STRIDE * bytes, 0);
    gl.vertexAttribPointer(look, 3, gl.FLOAT, false, SCREEN_STRIDE * bytes, 4 * bytes);
    this.glass = gl.getUniformLocation(program, "glass");
    gl.enable(gl.DEPTH_TEST);
    gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
  }

  draw(width: number, height: number, pieces: readonly Drawn[]): HTMLCanvasElement {
    const { gl, canvas } = this;
    // Only ever grows, because giving it a new size is slow. The picture sits in the lower left corner.
    if (canvas.width < width || canvas.height < height) {
      canvas.width = Math.max(canvas.width, width);
      canvas.height = Math.max(canvas.height, height);
    }
    gl.viewport(0, 0, width, height);
    gl.clearColor(0, 0, 0, 0);
    gl.depthMask(true);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    for (const glass of [false, true]) {
      gl.uniform1i(this.glass, glass ? 1 : 0);
      gl.depthMask(!glass);
      if (glass) gl.enable(gl.BLEND);
      else gl.disable(gl.BLEND);
      for (const piece of pieces) {
        if (piece.glass !== glass) continue;
        gl.bindTexture(gl.TEXTURE_2D, this.texture(piece.texture));
        gl.bufferData(gl.ARRAY_BUFFER, piece.screen, gl.STREAM_DRAW);
        gl.drawArrays(gl.TRIANGLES, 0, piece.screen.length / SCREEN_STRIDE);
      }
    }
    return canvas;
  }

  private texture(source: Texture): WebGLTexture {
    const { gl } = this;
    let texture = this.textures.get(source);
    if (texture) {
      // The last used one is at the end of the map.
      this.textures.delete(source);
    } else {
      texture = gl.createTexture()!;
      gl.bindTexture(gl.TEXTURE_2D, texture);
      gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source.image);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    }
    this.textures.set(source, texture);
    if (this.textures.size > 24) {
      const [oldest, unused] = this.textures.entries().next().value!;
      gl.deleteTexture(unused);
      this.textures.delete(oldest);
    }
    return texture;
  }

  /** Gives the memory back once no preview is left. */
  close(): void {
    this.gl.getExtension("WEBGL_lose_context")?.loseContext();
  }
}

let shared: Graphics | null = null;
let failures = 0;
let users = 0;
let closing: ReturnType<typeof setTimeout> | undefined;

/**
 * On Linux the graphics driver is loaded into the launcher's own process the first time something
 * asks for it, which costs about 100 MB. Windows and macOS have it in memory anyway.
 */
const ON_LINUX = typeof navigator !== "undefined" && /Linux|X11/.test(navigator.userAgent);

/** The shared graphics context, or null where the launcher has to draw without one. */
export function graphics(): Graphics | null {
  if (ON_LINUX) return null;
  if (shared?.lost) {
    shared = null;
    failures += 1;
  }
  if (!shared && failures < 3) {
    try {
      shared = new Graphics();
    } catch {
      failures = 3;
    }
  }
  return shared;
}

/** Says that a preview is on the page. Call the answer when it is gone. */
export function useGraphics(): () => void {
  users += 1;
  clearTimeout(closing);
  return () => {
    users -= 1;
    if (users > 0) return;
    // Moving from one page with a preview to the next should not start over.
    closing = setTimeout(() => {
      shared?.close();
      shared = null;
    }, 20_000);
  };
}
