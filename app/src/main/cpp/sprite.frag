#version 450
layout(location=0) in vec2 point;
layout(location=1) in vec4 color;
layout(location=2) in float radius;
layout(location=0) out vec4 result;
void main(){
    vec2 edge=abs(point)-1.+radius;
    float distance=length(max(edge,0.))+min(max(edge.x,edge.y),0.)-radius;
    float aa=max(fwidth(distance),.001);
    float alpha=color.a*(1.-smoothstep(-aa,aa,distance));
    result=vec4(color.rgb*alpha,alpha);
}
