#version 120
// Aether Sample: keep the center neutral and gently darken the edges.
uniform sampler2D colortex0;
uniform vec3 controls;
varying vec2 texcoord;

void main() {
    vec4 pixel = texture2D(colortex0, texcoord);
    float luminance = dot(pixel.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 rgb = mix(vec3(luminance), pixel.rgb, controls.x);
    rgb = (rgb - 0.5) * controls.y + 0.5;
    vec2 p = texcoord * 2.0 - 1.0;
    float shade = 1.0 - 0.12 * smoothstep(0.35, 1.7, dot(p, p));
    gl_FragColor = vec4(clamp(rgb * shade, 0.0, 1.0), pixel.a);
}
