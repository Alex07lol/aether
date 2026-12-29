#version 120
uniform sampler2D tex;
uniform vec2 direction;
void main() {
    vec2 uv = gl_TexCoord[0].xy;
    vec3 color = texture2D(tex, uv).rgb * 0.227027;
    color += texture2D(tex, uv + direction * 1.384615).rgb * 0.316216;
    color += texture2D(tex, uv - direction * 1.384615).rgb * 0.316216;
    color += texture2D(tex, uv + direction * 3.230769).rgb * 0.070270;
    color += texture2D(tex, uv - direction * 3.230769).rgb * 0.070270;
    gl_FragColor = vec4(color, 1.0);
}
