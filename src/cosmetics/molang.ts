/**
 * The small part of Molang that Blockbench animations use for a keyframe's number, such as
 * `math.sin(query.anim_time * 180) * 5`. Anything else counts as 0, like in Blockbench.
 */
const DEGREE = Math.PI / 180;

const FUNCTIONS: Record<string, (...args: number[]) => number> = {
  "math.sin": (a) => Math.sin(a * DEGREE),
  "math.cos": (a) => Math.cos(a * DEGREE),
  "math.abs": Math.abs,
  "math.floor": Math.floor,
  "math.ceil": Math.ceil,
  "math.round": Math.round,
  "math.trunc": Math.trunc,
  "math.sqrt": Math.sqrt,
  "math.exp": Math.exp,
  "math.ln": Math.log,
  "math.pow": Math.pow,
  "math.mod": (a, b) => a % b,
  "math.min": Math.min,
  "math.max": Math.max,
  "math.clamp": (a, low, high) => Math.min(high, Math.max(low, a)),
  "math.lerp": (a, b, t) => a + (b - a) * t,
};

export type Expression = (time: number) => number;

export function expression(source: unknown): Expression {
  if (typeof source === "number") return Number.isFinite(source) ? () => source : () => 0;
  if (typeof source !== "string") return () => 0;
  const plain = source.trim() === "" ? 0 : Number(source);
  if (Number.isFinite(plain)) return () => plain;
  try {
    const parsed = parse(source.toLowerCase());
    return (time) => {
      const value = parsed(time);
      return Number.isFinite(value) ? value : 0;
    };
  } catch {
    return () => 0;
  }
}

function parse(source: string): Expression {
  if (source.length > 1000) throw new Error("too long");
  const tokens = source.match(/\d+\.?\d*|\.\d+|[a-z_][\w.]*|[-+*/(),]|\S/g) ?? [];
  let at = 0;
  let depth = 0;
  const take = (token: string) => (tokens[at] === token ? ((at += 1), true) : false);
  const expect = (token: string) => {
    if (!take(token)) throw new Error(`missing ${token}`);
  };

  const sum = (): Expression => {
    let left = product();
    for (;;) {
      const a = left;
      if (take("+")) {
        const b = product();
        left = (t) => a(t) + b(t);
      } else if (take("-")) {
        const b = product();
        left = (t) => a(t) - b(t);
      } else return left;
    }
  };
  const product = (): Expression => {
    let left = value();
    for (;;) {
      const a = left;
      if (take("*")) {
        const b = value();
        left = (t) => a(t) * b(t);
      } else if (take("/")) {
        const b = value();
        left = (t) => a(t) / b(t);
      } else return left;
    }
  };
  const value = (): Expression => {
    depth += 1;
    if (depth > 40) throw new Error("too deep");
    const result = one();
    depth -= 1;
    return result;
  };
  const one = (): Expression => {
    if (take("-")) {
      const inner = value();
      return (t) => -inner(t);
    }
    if (take("+")) return value();
    if (take("(")) {
      const inner = sum();
      expect(")");
      return inner;
    }
    const token = tokens[at];
    if (token === undefined) throw new Error("ends too soon");
    at += 1;
    if (/^[\d.]/.test(token)) return () => Number(token);
    if (token === "math.pi") return () => Math.PI;
    if (["query.anim_time", "q.anim_time", "query.life_time", "q.life_time"].includes(token)) return (t) => t;
    if (!Object.prototype.hasOwnProperty.call(FUNCTIONS, token)) throw new Error(`unknown ${token}`);
    const run = FUNCTIONS[token];
    const args: Expression[] = [];
    expect("(");
    if (!take(")")) {
      do args.push(sum());
      while (take(","));
      expect(")");
    }
    return (t) => run(...args.map((arg) => arg(t)));
  };

  const result = sum();
  if (at !== tokens.length) throw new Error("not a number");
  return result;
}
