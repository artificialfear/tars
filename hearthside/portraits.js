// Ember (formerly Hearthside) pixel portraits: hand-built 36x40 sprites drawn by Claude from Mat's photos (no photos are kept here).
// Each portrait is a recipe of layered shapes; an auto outline pass gives the Stardew-style dark edge.
(function(){
const W=36, H=40;

function makeGrid(){ return Array.from({length:H},()=>Array(W).fill(null)); }
function set(g,x,y,c){ x=Math.round(x); y=Math.round(y); if(x>=0&&x<W&&y>=0&&y<H&&c) g[y][x]=c; }
function rect(g,x,y,w,h,c){ for(let j=0;j<h;j++) for(let i=0;i<w;i++) set(g,x+i,y+j,c); }
function ell(g,cx,cy,rx,ry,c,test){ for(let y=Math.floor(cy-ry);y<=Math.ceil(cy+ry);y++) for(let x=Math.floor(cx-rx);x<=Math.ceil(cx+rx);x++){ const d=((x-cx)/rx)**2+((y-cy)/ry)**2; if(d<=1.0&&(!test||test(x,y))) set(g,x,y,c);} }
function poly(g,pts,c){ // scanline fill
  const ys=pts.map(p=>p[1]); const y0=Math.floor(Math.min(...ys)), y1=Math.ceil(Math.max(...ys));
  for(let y=y0;y<=y1;y++){ const xs=[]; for(let i=0;i<pts.length;i++){ const [ax,ay]=pts[i],[bx,by]=pts[(i+1)%pts.length]; if((ay<=y+0.5&&by>y+0.5)||(by<=y+0.5&&ay>y+0.5)) xs.push(ax+(y+0.5-ay)*(bx-ax)/(by-ay)); }
    xs.sort((a,b)=>a-b); for(let k=0;k<xs.length;k+=2) for(let x=Math.round(xs[k]);x<Math.round(xs[k+1]);x++) set(g,x,y,c); }
}
function shade(hex,f){ const n=parseInt(hex.slice(1),16); let r=n>>16,g=(n>>8)&255,b=n&255; r=Math.min(255,Math.max(0,r*f|0)); g=Math.min(255,Math.max(0,g*f|0)); b=Math.min(255,Math.max(0,b*f|0)); return "#"+((1<<24)+(r<<16)+(g<<8)+b).toString(16).slice(1); }

// ---- shared body parts ----
function shoulders(g,c,opts={}){
  const top=opts.top||30;
  poly(g,[[3,40],[5,top+3],[10,top],[26,top],[31,top+3],[33,40]],c);
  // side shading
  for(let y=top;y<40;y++) for(let x=0;x<W;x++) if(g[y][x]===c && x>=27) g[y][x]=shade(c,0.8);
}
function neck(g,skin){ rect(g,15,24,6,7,shade(skin,0.82)); }
function head(g,skin){
  ell(g,18,17,7.5,9,skin);
  // jaw taper
  for(const [x,y] of [[11,22],[25,22],[11,23],[25,23],[12,24],[24,24]]) set(g,x,y,null);
  // cheek shading on the right
  for(let y=10;y<26;y++) for(let x=22;x<W;x++) if(g[y][x]===skin) g[y][x]=shade(skin,0.9);
  // ears
  set(g,10,17,shade(skin,0.88)); set(g,10,18,shade(skin,0.88)); set(g,26,17,shade(skin,0.8)); set(g,26,18,shade(skin,0.8));
}
function eyes(g,y,opts={}){
  const c=opts.color||"#2a1c18";
  if(opts.happy){ // smiling squint
    for(const ex of [14,21]){ set(g,ex,y,c); set(g,ex+1,y-1,c); set(g,ex+2,y,c); }
  } else {
    for(const ex of [14,21]){ set(g,ex,y,"#fbf4ea"); set(g,ex+1,y,c); set(g,ex+1,y-1,c); set(g,ex+2,y,"#fbf4ea"); }
  }
  if(opts.brow){ for(const ex of [13,21]) rect(g,ex,y-3,4,1,opts.brow); }
}
function mouth(g,y,kind,skin){
  if(kind==="smile"){ set(g,16,y,"#7a2f2a"); rect(g,17,y+1,3,1,"#7a2f2a"); set(g,20,y,"#7a2f2a"); rect(g,17,y,3,1,"#fbf4ea"); }
  else if(kind==="grin"){ set(g,15,y,"#7a2f2a"); rect(g,16,y+1,5,1,"#7a2f2a"); set(g,21,y,"#7a2f2a"); rect(g,16,y,5,1,"#fbf4ea"); }
  else { rect(g,16,y,5,1,shade(skin,0.62)); }
}
function nose(g,y,skin){ set(g,18,y,shade(skin,0.78)); set(g,19,y+1,shade(skin,0.78)); }
function blush(g,y){ set(g,13,y,"#e8988a"); set(g,23,y,"#d88a80"); }

// ---- outline pass ----
function outline(g){
  const o=makeGrid();
  for(let y=0;y<H;y++) for(let x=0;x<W;x++){
    if(g[y][x]) continue;
    for(const [dx,dy] of [[1,0],[-1,0],[0,1],[0,-1]]){ const nx=x+dx,ny=y+dy; if(nx>=0&&nx<W&&ny>=0&&ny<H&&g[ny][nx]&&g[ny][nx]!=="BG"){ o[y][x]="#1c1420"; break; } }
  }
  for(let y=0;y<H;y++) for(let x=0;x<W;x++) if(o[y][x]&&!g[y][x]) g[y][x]=o[y][x];
}

// ---------------- the five portraits ----------------
const SK={ fair:"#f2c9a8", warm:"#eebc98", tan:"#e2ab84" };

const RECIPES={
  // Mom — blonde shoulder-length hair, side-swept bangs, black top, big smile
  mom(g){
    const hair="#e3c27a", hairD="#b8954f", hairL="#f4dc9e";
    ell(g,18,20,11,14,hair);                  // hair mass behind, falls to shoulders
    rect(g,7,22,5,10,hair); rect(g,24,22,5,10,hairD);
    shoulders(g,"#2b2630",{top:30});
    rect(g,13,30,10,2,"#2b2630");
    neck(g,SK.fair); head(g,SK.fair);
    // side-swept fringe sweeping from her right to left
    poly(g,[[10,13],[11,8],[15,5],[22,5],[26,9],[26,14],[22,11],[16,12],[12,16]],hair);
    poly(g,[[10,13],[12,9],[16,9],[13,15],[11,19]],hairL);
    rect(g,24,11,3,12,hairD); rect(g,10,15,2,9,hair);
    for(let i=0;i<5;i++) set(g,15+i*2,6+((i%2)),hairL);
    eyes(g,18,{happy:true,brow:"#b8954f"}); nose(g,20,SK.fair); mouth(g,22,"grin",SK.fair); blush(g,21);
    set(g,14,22,shade(SK.fair,0.85)); set(g,22,22,shade(SK.fair,0.8)); // smile lines
  },
  // Chris (brother) — dark purple hood up, full dark beard, denim vest with patches
  chris(g){
    const hood="#3d2a52", hoodD="#2a1c3a", beard="#3a2418", beardL="#5a3a26";
    ell(g,18,16,12,13,hood);                  // hood shape
    poly(g,[[5,40],[6,26],[30,26],[31,40]],hood);
    shoulders(g,"#6f7d8f",{top:31});          // denim vest
    rect(g,13,30,10,10,"#2a1c3a");           // hoodie front
    rect(g,15,32,6,6,"#e8c23a");             // yellow shirt graphic
    rect(g,16,33,4,1,"#7a3aa0"); rect(g,17,35,2,2,"#7a3aa0");
    rect(g,6,33,3,3,"#c0503a"); rect(g,27,34,3,2,"#d8a83a"); rect(g,7,37,3,2,"#4a8a5a"); // patches
    for(let y=31;y<40;y+=3) set(g,11,y,"#9aa8b8");
    head(g,SK.warm);
    // hood rim over the forehead
    poly(g,[[8,14],[10,7],[14,4],[22,4],[26,7],[28,14],[25,10],[18,8],[11,10]],hoodD);
    // beard: full and long
    poly(g,[[10,18],[11,23],[13,28],[16,31],[20,31],[23,28],[25,23],[26,18],[24,21],[21,21],[18,20],[15,21],[12,21]],beard);
    rect(g,14,21,8,1,beard);                  // mustache
    set(g,15,24,beardL); set(g,19,26,beardL); set(g,21,24,beardL); set(g,17,28,beardL);
    rect(g,16,23,4,1,"#7a3a30");              // mouth peeking through
    eyes(g,17,{brow:"#2a1810"}); nose(g,19,SK.warm);
  },
  // Jon — tousled blonde hair swept up, stubble, black tee, silver chain
  jon(g){
    const hair="#e6c46a", hairD="#c09a42", hairL="#f6e09a";
    shoulders(g,"#25232a",{top:30});
    rect(g,13,30,10,2,"#25232a");
    neck(g,SK.fair); head(g,SK.fair);
    // chain
    for(let x=13;x<=23;x++) set(g,x,31+Math.round(Math.abs(x-18)/3>1?0:1.5-Math.abs(x-18)/3),"#d8dde4");
    poly(g,[[13,31],[18,35],[23,31],[22,31],[18,34],[14,31]],"#c8cdd6");
    // messy swept-up top
    poly(g,[[9,15],[9,9],[11,5],[14,3],[16,1],[18,3],[20,0],[22,3],[25,2],[26,6],[28,9],[27,15],[25,11],[20,9],[15,9],[11,12]],hair);
    set(g,13,2,hair); set(g,24,1,hair); set(g,28,6,hair);
    for(const [x,y] of [[14,5],[17,4],[20,3],[23,5],[12,8],[19,6]]) { set(g,x,y,hairL); set(g,x+1,y,hairL); }
    rect(g,24,9,3,4,hairD); rect(g,10,11,2,5,hairD);
    // stubble
    for(let y=21;y<=25;y++) for(let x=13;x<=23;x++) if(((x*7+y*3)%5===0) && y>=22 && g[y][x]&&g[y][x].startsWith("#")) set(g,x,y,"#d8b088");
    eyes(g,17,{brow:"#b8924a"}); nose(g,19,SK.fair); mouth(g,22,"flat",SK.fair);
  },
  // Dustin — backwards black cap, green-tinted sunglasses, brown beard, brown long-sleeve
  dustin(g){
    const beard="#6a4428", beardL="#8a5a36";
    shoulders(g,"#5a4436",{top:30});
    rect(g,14,33,8,5,"#3aa89a"); rect(g,15,34,6,1,"#1c1420"); // teal shirt graphic
    neck(g,SK.tan); head(g,SK.tan);
    // backwards cap
    ell(g,18,10,9,6,"#1e1e24", (x,y)=>y<=12);
    rect(g,9,11,18,2,"#2c2c34");
    rect(g,8,12,4,2,"#1e1e24");              // strap/bill stub at the back
    set(g,18,5,"#3a3a44");
    rect(g,16,11,4,2,"#5a3a22"); rect(g,16,10,4,1,"#c8c8d0"); // strap opening showing hair
    // hair peeking out
    rect(g,10,13,1,3,"#5a3a22"); rect(g,26,13,1,3,"#4a2e1a");
    // sunglasses
    rect(g,12,16,5,3,"#1a3a2e"); rect(g,19,16,5,3,"#1a3a2e"); rect(g,17,16,2,1,"#1c1420");
    set(g,13,16,"#4ab890"); set(g,20,16,"#4ab890"); set(g,14,17,"#2e7a5e"); set(g,21,17,"#2e7a5e");
    // beard
    poly(g,[[10,17],[11,22],[13,26],[16,28],[20,28],[23,26],[25,22],[26,17],[24,21],[18,20],[12,21]],beard);
    rect(g,15,21,7,1,beard);
    set(g,14,24,beardL); set(g,20,25,beardL); set(g,22,22,beardL);
    // big grin
    rect(g,16,23,5,1,"#fbf4ea"); set(g,15,22,"#7a3a30"); set(g,21,22,"#7a3a30"); rect(g,16,24,5,1,"#7a3a30");
    nose(g,19,SK.tan);
  },
  // Emily — brown chin-length bob, side part, big smile, coral top
  emily(g){
    const hair="#7a4a2a", hairD="#5a341c", hairL="#9a6238";
    ell(g,18,17,11,12,hair);                   // bob volume
    rect(g,7,17,4,9,hair); rect(g,25,17,4,9,hairD);
    shoulders(g,"#e8806e",{top:30});
    rect(g,14,30,8,2,shade("#e8806e",0.9));
    neck(g,SK.fair); head(g,SK.fair);
    // side-parted fringe
    poly(g,[[10,15],[10,9],[13,6],[18,5],[24,6],[27,10],[27,16],[24,10],[19,9],[16,10],[12,13]],hair);
    poly(g,[[11,12],[13,7],[17,6],[14,10]],hairL);
    rect(g,9,15,2,11,hair); rect(g,25,14,2,11,hairD);
    set(g,8,26,hair); set(g,27,26,hairD);
    eyes(g,18,{brow:"#5a341c",color:"#4a6a3a"}); nose(g,20,SK.fair); mouth(g,22,"grin",SK.fair); blush(g,21);
  },
  // Chris White — navy three-piece suit, short dark hair with faded sides, big smile, peach boutonniere
  chrisw(g){
    const skin="#e8b98a", hair="#1e1a1c", suit="#2c3f78";
    shoulders(g,suit,{top:30});
    poly(g,[[14,30],[18,38],[22,30]],"#f4f2ee");      // white shirt
    rect(g,17,31,2,7,"#262b4a"); set(g,17,33,"#6a6aa0"); set(g,18,35,"#6a6aa0"); // patterned tie
    poly(g,[[12,30],[17,39],[14,40],[10,33]],shade(suit,1.15)); poly(g,[[24,30],[19,39],[22,40],[26,33]],shade(suit,0.9)); // lapels
    rect(g,23,33,2,2,"#e89a7a"); set(g,25,33,"#7aa06a"); set(g,22,35,"#7aa06a"); // boutonniere
    neck(g,skin); head(g,skin);
    // short hair, spiky top, faded sides
    poly(g,[[10,13],[10,9],[12,6],[15,4],[20,3],[24,5],[26,8],[26,13],[24,9],[18,8],[12,9]],hair);
    rect(g,10,12,1,4,shade(skin,0.75)); rect(g,26,12,1,4,shade(skin,0.7));
    set(g,14,4,hair); set(g,17,3,hair); set(g,21,2,hair);
    eyes(g,17,{happy:true,brow:"#1e1a1c"}); nose(g,19,skin); mouth(g,21,"grin",skin); blush(g,20);
  },
  // Kevin — black ball cap with a red logo, red shirt under a black zip jacket, clean-shaven
  kevin(g){
    const skin=SK.fair;
    shoulders(g,"#1e1f26",{top:30});
    poly(g,[[14,30],[18,36],[22,30]],"#c8302a");      // red shirt
    rect(g,18,33,1,7,"#4a4c56");                      // zipper
    rect(g,9,33,3,1,"#e8e8ee");                       // little FILA tag
    neck(g,skin); head(g,skin);
    rect(g,10,12,1,3,"#5a3e28"); rect(g,26,12,1,3,"#4a3220"); // hair under cap
    ell(g,18,10,9,6,"#22232a",(x,y)=>y<=12);          // crown
    rect(g,8,12,21,2,"#22232a"); rect(g,7,13,18,1,"#2e2f38"); // bill, angled
    rect(g,16,7,4,3,"#c8302a"); set(g,17,8,"#1e1f26"); set(g,19,7,"#1e1f26"); // red logo
    eyes(g,17,{brow:"#5a3e28"}); nose(g,19,skin);
    rect(g,16,22,5,1,shade(skin,0.6)); set(g,15,21,shade(skin,0.7)); set(g,21,21,shade(skin,0.7)); // pursed "oops" mouth
  },
  // Mark — short light-brown swept hair, gentle smile, gray blazer over a lavender shirt
  mark(g){
    const skin=SK.fair, hair="#9a6a3e", hairL="#b8864e", blazer="#55555e";
    shoulders(g,blazer,{top:30});
    poly(g,[[13,30],[18,38],[23,30]],"#cdbfd8");      // lavender shirt
    poly(g,[[12,30],[17,39],[13,40],[10,33]],shade(blazer,1.15)); poly(g,[[24,30],[19,39],[23,40],[26,33]],shade(blazer,0.9));
    set(g,18,33,"#8a7a96"); set(g,18,36,"#8a7a96");   // buttons
    neck(g,skin); head(g,skin);
    poly(g,[[10,14],[10,9],[13,5],[18,4],[24,5],[26,9],[26,14],[24,10],[19,8],[14,9],[11,11]],hair);
    poly(g,[[13,7],[17,5],[22,5],[19,7]],hairL);
    rect(g,10,11,1,4,hair); rect(g,26,11,1,4,shade(hair,0.85));
    eyes(g,17,{brow:"#7a5230",color:"#4a6a7a"}); nose(g,19,skin); mouth(g,22,"smile",skin); blush(g,21);
  },
  // Brandon — messy brown hair, dark rectangular glasses, mustache and short beard, black check shirt
  brandon(g){
    const skin=SK.fair, hair="#6a4428", hairL="#8a5a34", beard="#7a5232";
    shoulders(g,"#25262a",{top:30});
    for(let y=31;y<40;y+=2) for(let x=4;x<33;x+=2) if(g[y][x]) set(g,x,y,"#3a3c40"); // check pattern
    poly(g,[[14,30],[18,35],[22,30]],"#141418");      // black tee
    rect(g,16,32,1,2,"#e8c23a"); set(g,19,33,"#4a8ad8");  // shirt graphic peeking
    neck(g,skin); head(g,skin);
    // messy hair, a bit long on top
    poly(g,[[9,16],[9,9],[11,5],[15,3],[20,2],[25,4],[27,8],[27,15],[25,10],[21,8],[16,10],[12,9],[11,13]],hair);
    for(const [x,y] of [[13,4],[18,3],[22,4],[15,6],[24,6]]) set(g,x,y,hairL);
    set(g,12,3,hair); set(g,26,3,hair); rect(g,9,13,2,5,hair);
    // glasses
    rect(g,12,15,6,4,"#1c1420"); rect(g,19,15,6,4,"#1c1420"); rect(g,13,16,4,2,"#c4d2da"); rect(g,20,16,4,2,"#c4d2da"); set(g,18,16,"#1c1420");
    set(g,14,17,"#2a1c18"); set(g,21,17,"#2a1c18");
    // mustache + short beard
    rect(g,15,21,7,1,beard); set(g,14,22,beard); set(g,22,22,beard);
    poly(g,[[12,22],[13,25],[16,27],[20,27],[23,25],[24,22],[22,23],[18,24],[14,23]],beard);
    for(const [x,y] of [[13,23],[23,23],[17,25],[20,26]]) set(g,x,y,shade(beard,1.2));
    rect(g,16,22,5,1,shade(skin,0.6));
    nose(g,19,skin);
  },
};

function build(name){
  const g=makeGrid(); RECIPES[name](g); outline(g); return g;
}
function drawPortrait(ctx,name,ox,oy,scale=1){
  if(!RECIPES[name]) return false;
  const g=build(name);
  for(let y=0;y<H;y++) for(let x=0;x<W;x++){ const c=g[y][x]; if(c&&c!=="BG"){ ctx.fillStyle=c; ctx.fillRect(ox+x*scale,oy+y*scale,scale,scale);} }
  return true;
}
window.HearthPortraits={ draw:drawPortrait, names:Object.keys(RECIPES), W, H };
})();
