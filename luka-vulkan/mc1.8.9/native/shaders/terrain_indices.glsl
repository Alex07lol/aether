// One permutation followed by the six indices of every sorted quad.
void emitOrder(uint start,uint rank,uint index) {
    w[start+rank]=index;
    uint at=start+pc.count+rank*6;
    uint base=index*4;
    w[at]=base;
    w[at+1]=base+1;
    w[at+2]=base+2;
    w[at+3]=base;
    w[at+4]=base+2;
    w[at+5]=base+3;
}
