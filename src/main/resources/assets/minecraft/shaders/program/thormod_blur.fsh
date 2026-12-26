#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 BlurDir;
uniform float Radius;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main() {
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (float i = -Radius; i <= Radius; i += 1.0) {
        sum += texture(DiffuseSampler, texCoord + oneTexel * BlurDir * i).rgb;
        total += 1.0;
    }
    fragColor = vec4(sum / total, 1.0);
}
