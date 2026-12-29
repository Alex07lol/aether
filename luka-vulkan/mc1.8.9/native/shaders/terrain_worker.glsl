layout(local_size_x=64) in;
layout(set=0,binding=0,std430) coherent buffer Data { uint w[]; };
layout(push_constant) uniform Args { uint dst; uint count; } pc;
