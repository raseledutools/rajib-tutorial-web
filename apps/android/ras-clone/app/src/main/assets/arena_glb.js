/* Rigged human GLB characters for the debate arena (Ready Player Me sample avatar from the three.js examples).
 * Everyone (debaters + judge) is a humanoid with a real skeleton and mouthOpen / mouthSmile morphs for lip-sync.
 * Debaters get a shirt + hat in their AI's colour; the judge keeps the original outfit. Toon (cartoon) shaded.
 * If loading fails the arena keeps its built-in procedural characters.
 * The character "proxy" values written by animChar() in arena.html (head, arms, mouth, mood) drive the skeleton. */
(function(){
"use strict";
var T=window.THREE,L=window.ArenaGLBLibs,M=window.__ARENA_GLB;
var AG=window.ArenaGLB={ready:false,failed:false,real:false,_cb:[],inst:[],
  onReady:function(f){if(AG.ready)f();else AG._cb.push(f)},
  reset:function(){AG.inst=[]}};
if(!T||!L||!M){AG.failed=true;return}

var HUMAN=null;
function buf(s){var b=atob(s),n=b.length,u=new Uint8Array(n);for(var i=0;i<n;i++)u[i]=b.charCodeAt(i);return u.buffer}
function parse(s){
  return new Promise(function(res,rej){
    // WebView on file:// can't fetch() blob: URLs reliably, so decode textures through <img> instead of ImageBitmap
    var cib=window.createImageBitmap;
    try{window.createImageBitmap=undefined;new L.GLTFLoader().parse(buf(s),"",res,rej)}
    catch(e){rej(e)}
    finally{window.createImageBitmap=cib}
  });
}
parse(M.human).then(function(r){
  HUMAN=r;window.__ARENA_GLB=M=null;
  AG.ready=true;var q=AG._cb;AG._cb=[];q.forEach(function(f){try{f()}catch(e){}});
}).catch(function(e){AG.failed=true;AG.error=String(e)});

/* ---------- shared helpers ---------- */
/* the arena is lit strongly (spot + point + hemisphere), so the toon ramps top out well below 255 to keep colours from washing out */
var grads={};
function gradient(kind){
  kind=kind||"human";
  if(!grads[kind]){
    var v=[95,160,225];
    var g=new T.DataTexture(new Uint8Array([v[0],v[0],v[0]+8,255, v[1],v[1],v[1]+8,255, v[2],v[2],v[2]+8,255]),3,1,T.RGBAFormat);
    g.minFilter=g.magFilter=T.NearestFilter;g.generateMipmaps=false;g.needsUpdate=true;grads[kind]=g;
  }
  return grads[kind];
}
function toon(src,color,emissive,kind){
  var m=new T.MeshToonMaterial({color:color!=null?color:src.color,gradientMap:gradient(kind),map:src.map||null,normalMap:src.normalMap||null,
    alphaMap:src.alphaMap||null,transparent:src.transparent,opacity:src.opacity,alphaTest:src.alphaTest,side:src.side});
  m.name=src.name;m.emissive=new T.Color(emissive!=null?emissive:0x000000);m.userData.base=m.emissive.clone();
  return m;
}
var _qh=new T.Quaternion(),_qp=new T.Quaternion(),_qr=new T.Quaternion(),_qd=new T.Quaternion(),_e=new T.Euler();
/* rotate `bone` by a delta given in the character's own frame (x forward-raise, z sideways), on top of its current pose */
function delta(holder,bone,ex,ey,ez,pre){
  holder.getWorldQuaternion(_qh);bone.parent.getWorldQuaternion(_qp);
  _qr.copy(_qh).invert().multiply(_qp);
  _e.set(ex,ey,ez,"XYZ");_qd.setFromEuler(_e);if(pre)_qd.multiply(pre);
  _qp.copy(_qr).invert().multiply(_qd).multiply(_qr).multiply(bone.quaternion);
  bone.quaternion.copy(_qp);
}
function lerp(a,b,k){return a+(b-a)*k}
function flash(mats,f){
  for(var i=0;i<mats.length;i++){var m=mats[i];
    if(f>.01)m.emissive.setRGB(f*.6,f*.08,f*.08);else m.emissive.copy(m.userData.base)}
}

/* ---------- human judge ---------- */
function makeHuman(id,col){
  var judge=id==="judge",tint=new T.Color(col);
  var I={kind:"human",mats:[],morphMeshes:[],topY:2.35};
  var root=L.SkeletonUtils.clone(HUMAN.scene);
  var holder=new T.Group();holder.add(root);I.holder=holder;
  var meshes=[];root.traverse(function(o){if(o.isMesh)meshes.push(o)});
  meshes.forEach(function(o){
    var src=o.material,m=toon(src,null,null,"human");
    if(!judge){
      // debaters: shirt + hat in the AI's colour (flat, no texture) so they can be told apart; some go clean-shaven
      if(o.name==="Wolf3D_Outfit_Top"||o.name==="Wolf3D_Headwear"){m.map=null;m.color.copy(tint)}
      if(o.name==="Wolf3D_Beard"&&(id==="gemini"||id==="chatgpt"))o.visible=false;
    }
    // realistic (PBR) twin of the toon material, switched by AG.setReal()
    var pb=src.clone();pb.userData={};
    if(m.map===null&&src.map){pb.map=null;pb.color.copy(m.color)}
    pb.metalness=Math.min(pb.metalness||0,.1);pb.roughness=o.name==="Wolf3D_Outfit_Footwear"?.5:.62;
    pb.emissive=pb.emissive||new T.Color(0);pb.userData.base=pb.emissive.clone();
    o.userData.toon=m;o.userData.pbr=pb;
    o.material=AG.real?pb:m;o.castShadow=AG.real;I.mats.push(m,pb);
    if(o.morphTargetDictionary&&o.morphTargetDictionary.mouthOpen!==undefined)I.morphMeshes.push(o);
  });
  I.meshes=meshes;
  var B=function(n){return root.getObjectByName(n)};
  I.b={head:B("Head"),neck:B("Neck"),spine:B("Spine2"),spine1:B("Spine1"),spine0:B("Spine"),shL:B("LeftShoulder"),shR:B("RightShoulder"),
    eyeL:B("LeftEye"),eyeR:B("RightEye"),aL:B("LeftArm"),aR:B("RightArm"),fL:B("LeftForeArm"),fR:B("RightForeArm")}; // Left = +x side
  I.rest=Object.keys(I.b).filter(function(k){return I.b[k]}).map(function(k){return{b:I.b[k],q:I.b[k].quaternion.clone()}});
  I.eye={x:0,y:0,tx:0,ty:0,next:0,sway:0};
  // the avatar is in an A-pose: swing the arms down to the sides first (±~30°)
  I.preL=new T.Quaternion().setFromEuler(new T.Euler(0,0,-.53));
  I.preR=new T.Quaternion().setFromEuler(new T.Euler(0,0,.53));
  holder.scale.setScalar(1.1);holder.position.y=.1;
  return I;
}
function humanTick(I,c,f){
  I.rest.forEach(function(r){r.b.quaternion.copy(r.q)});
  var h=I.holder,b=I.b,t=f.t,ph=c.ph;
  function D(bone,x,y,z,pre){if(bone)delta(h,bone,x,y,z,pre)}
  // --- breathing (slow, tiny) + weight shift + low-frequency head drift, so nobody ever stands frozen
  var br=Math.sin(t*1.75+ph);
  h.rotation.z=Math.sin(t*.45+ph)*.012;
  var pose=f.sad?.12:f.angry?.06:f.shocked?-.08:f.happy?-.03:0;          // slump / lean in / flinch back / chest open
  var talk=f.spk?1:0;
  D(b.spine0,pose*.3+br*.006,0,Math.sin(t*.45+ph)*-.01);
  D(b.spine1,pose*.3+br*.01,c.head.rotation.y*.08,0);
  D(b.spine,pose*.4+br*.014,c.head.rotation.y*.12,Math.sin(t*.7+ph)*.01*(1+talk));
  // --- shoulders: rise with the breath, shrug when shocked or angry, drop when sad
  var sh=br*.012+(f.shocked?.14:f.angry?.07:f.sad?-.06:0)+f.beat*.03;
  D(b.shL,0,0,sh);D(b.shR,0,0,-sh);
  // --- arms (proxy aR is the +x arm = avatar's left, proxy aL the -x arm = avatar's right)
  var lx=c.aR.rotation.x,lz=c.aR.rotation.z,rx=c.aL.rotation.x,rz=c.aL.rotation.z;
  var wob=Math.sin(t*1.9+ph)*.02;
  D(b.aL,lx,0,lz,I.preL);D(b.fL,-.16-Math.max(0,-lx)*.5-f.beat*.18+wob,0,0);
  D(b.aR,rx,0,rz,I.preR);D(b.fR,-.16-Math.max(0,-rx)*.5-f.beat*.18-wob,0,0);
  // --- head: neck turns first, head follows, a little body twist; plus tiny involuntary movement
  var hy=c.head.rotation.y,hx=c.head.rotation.x,hz=c.head.rotation.z;
  var ny=Math.sin(t*.37+ph)*.018,nx=Math.sin(t*.53+ph*2)*.012,nz=Math.sin(t*.29+ph*3)*.012;
  D(b.neck,hx*.4+nx,hy*.33+ny,hz*.4+nz);
  D(b.head,hx*.6+nx,hy*.47+ny,hz*.6+nz);
  // --- eyes: look where the head points, with quick small saccades; glance up when thinking, down when sad
  var E=I.eye;
  if(t>E.next){
    var big=f.thk?.3:(f.spk&&Math.random()<.25?.3:.12);
    E.ty=(Math.random()*2-1)*big;E.tx=(Math.random()*2-1)*.06+(f.thk?-.2:f.sad?.18:0);
    E.next=t+(f.thk?.9:.7)+Math.random()*1.9;
  }
  E.x=lerp(E.x,E.tx,.28);E.y=lerp(E.y,E.ty,.28);
  D(b.eyeL,E.x,E.y,0);D(b.eyeR,E.x,E.y,0);
  // --- mouth: syllable-shaped opening + mood smile
  var open=Math.max(0,Math.min(1,(c.mo-.15)/2.2))*.95;
  var smile=f.happy?.9:f.angry?0:f.sad?0:f.spk?.2+f.beat*.15:.12+(f.win?.5:0);
  I.morphMeshes.forEach(function(o){var d=o.morphTargetDictionary,mi=o.morphTargetInfluences;
    mi[d.mouthOpen]=lerp(mi[d.mouthOpen]||0,open,.55);if(d.mouthSmile!==undefined)mi[d.mouthSmile]=lerp(mi[d.mouthSmile]||0,smile,.15)});
  if(I.gavel)I.gavel.rotation.z=.15+(f.bang>0?Math.abs(Math.sin(f.bang*9))*.75:0);
  flash(I.mats,f.flash);
}

/* ---------- public API used by arena.html ---------- */
/* Hides the procedural body parts in `parts` and puts a rigged character on `g`. Returns null if anything goes wrong. */
AG.setReal=function(on){
  AG.real=!!on;
  AG.inst.forEach(function(I){(I.meshes||[]).forEach(function(o){var m=AG.real?o.userData.pbr:o.userData.toon;if(m)o.material=m;o.castShadow=AG.real})});
};
AG.attach=function(id,g,parts,col){
  if(!AG.ready)return null;
  try{
    var I=makeHuman(id,col);
    I.inst=I;
    ["body","chest","head","aL","aR"].forEach(function(k){if(parts[k])parts[k].visible=false});
    if(parts.crown){g.add(parts.crown);parts.crown.position.set(0,I.topY,0)}
    g.add(I.holder);AG.inst.push(I);
    I.tick=function(c,f){try{humanTick(I,c,f)}catch(e){AG.tickError=String(e&&e.stack||e)}};
    return I;
  }catch(e){AG.error=String(e);return null}
};
AG.addBench=function(I,bench){
  // sound block + gavel on the judge's bench (hops when the judge bangs)
  var wood=new T.MeshToonMaterial({color:0x6b3f1d,gradientMap:gradient("human")});
  var blk=new T.Mesh(new T.CylinderGeometry(.13,.15,.06,20),wood);blk.position.set(.55,1.27,.12);bench.add(blk);
  var gav=new T.Group();gav.position.set(.55,1.34,.12);
  var hd=new T.Mesh(new T.CylinderGeometry(.06,.06,.2,16),wood);hd.rotation.z=Math.PI/2;hd.position.set(-.2,.06,0);
  var hl=new T.Mesh(new T.CylinderGeometry(.018,.018,.3,10),wood);hl.rotation.z=Math.PI/2;hl.position.set(-.04,.02,0);
  gav.add(hd);gav.add(hl);bench.add(gav);I.gavel=gav;
};
AG.perf=function(){};
})();
