#version 300 es

precision mediump float;

uniform sampler2D uTexture2D;

in vec2 vTexCoords;
out vec4 vFragColor;

void main() {
    vFragColor = texture(uTexture2D, vTexCoords);
}