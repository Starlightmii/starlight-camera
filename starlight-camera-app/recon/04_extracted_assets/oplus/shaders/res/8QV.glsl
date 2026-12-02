#version 300 es

layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aTexCoords;

precision mediump float;
out vec2 vTexCoords;

void main() {
    gl_Position = vec4(aPos, 1.0, 1.0);
    vTexCoords = aTexCoords;
}