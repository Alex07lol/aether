@group(0) @binding(0) var scene: texture_2d<f32>;
@group(0) @binding(1) var linear_sampler: sampler;

struct VertexOutput {
    @builtin(position) position: vec4<f32>,
    @location(0) uv: vec2<f32>,
}

@vertex
fn fullscreen(@builtin(vertex_index) index: u32) -> VertexOutput {
    let uv = vec2<f32>(f32((index << 1u) & 2u), f32(index & 2u));
    return VertexOutput(
        vec4<f32>(uv * vec2<f32>(2.0, -2.0) + vec2<f32>(-1.0, 1.0), 0.0, 1.0),
        uv,
    );
}

fn luma(c: vec3<f32>) -> f32 {
    return dot(c, vec3<f32>(0.299, 0.587, 0.114));
}

@fragment
fn filter(input: VertexOutput) -> @location(0) vec4<f32> {
    let dims = textureDimensions(scene);
    let pixel = 1.0 / vec2<f32>(f32(dims.x), f32(dims.y));
    let c = textureSample(scene, linear_sampler, input.uv);
    let n = textureSample(scene, linear_sampler, input.uv + vec2<f32>(0.0, pixel.y)).rgb;
    let s = textureSample(scene, linear_sampler, input.uv - vec2<f32>(0.0, pixel.y)).rgb;
    let e = textureSample(scene, linear_sampler, input.uv + vec2<f32>(pixel.x, 0.0)).rgb;
    let w = textureSample(scene, linear_sampler, input.uv - vec2<f32>(pixel.x, 0.0)).rgb;
    let lc = luma(c.rgb);
    let ln = luma(n);
    let ls = luma(s);
    let le = luma(e);
    let lw = luma(w);
    let lo = min(lc, min(min(ln, ls), min(le, lw)));
    let hi = max(lc, max(max(ln, ls), max(le, lw)));
    if hi - lo < 0.065 {
        return vec4<f32>(c.rgb, 1.0);
    }
    let gx = abs(le - lw);
    let gy = abs(ln - ls);
    let smooth_color = select(
        (s + c.rgb * 2.0 + n) * 0.25,
        (w + c.rgb * 2.0 + e) * 0.25,
        gx > gy,
    );
    let blend = clamp((hi - lo - 0.065) * 3.0, 0.0, 0.65);
    return vec4<f32>(mix(c.rgb, smooth_color, blend), 1.0);
}
