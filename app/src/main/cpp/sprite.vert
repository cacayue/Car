#version 450
layout(location=0) in vec4 rect;
layout(location=1) in vec4 tint;
layout(location=2) in vec2 shape;
layout(location=0) out vec2 point;
layout(location=1) out vec4 color;
layout(location=2) out float radius;
void main(){
    vec2 p=vec2(gl_VertexIndex&1,gl_VertexIndex>>1)*2.0-1.0;
    vec2 d=p*rect.zw;
    float a=shape.y;
    gl_Position=vec4((rect.xy+mat2(cos(a),sin(a),-sin(a),cos(a))*d)*2.-1.,0.,1.);
    point=p; color=tint; radius=shape.x;
}
