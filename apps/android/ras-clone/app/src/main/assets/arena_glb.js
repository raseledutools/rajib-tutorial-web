/* Rigged human GLB characters for the debate arena (Ready Player Me sample avatar from the three.js examples).
 * Everyone (debaters + judge) is a humanoid with a real skeleton and mouthOpen / mouthSmile morphs for lip-sync.
 * Debaters get a shirt + hat in their AI's colour; the judge keeps the original outfit. Toon (cartoon) shaded.
 * If loading fails the arena keeps its built-in procedural characters.
 * The character "proxy" values written by animChar() in arena.html (head, arms, mouth, mood) drive the skeleton. */
(function(){
"use strict";
var T=window.THREE,L=window.ArenaGLBLibs,M=window.__ARENA_GLB;
var AG=window.ArenaGLB={ready:false,failed:false,real:false,_cb:[],inst:[],alt:{},   // alt: {aiId: "Business_Male_05"} swaps one debater's body for a mode (Real Parliament)
 
  onReady:function(f){if(AG.ready)f();else AG._cb.push(f)},
  reset:function(){AG.inst=[]}};
if(!T||!L||!M){AG.failed=true;return}

var HUMAN=null;
/* --- mocap gesture clips (Mixamo "Talking", retargeted offline): played on top of the procedural pose while someone speaks --- */
var CLIPS={};
function decodeClip(c){var a=new Int16Array(buf(c.q)),f=new Float32Array(a.length),nb=c.bones.length,i,j,k;
  for(i=0;i<a.length;i++)f[i]=a[i]/32767;
  // mean pose of every bone: arms/forearms/spine use only the motion AROUND it (additive), so the procedural gestures are kept
  var inv=new Float32Array(nb*4);
  for(j=0;j<nb;j++){var s=[0,0,0,0],r0=j*4;
    for(i=0;i<c.n;i++){var o=(i*nb+j)*4,sg=(f[o]*f[r0]+f[o+1]*f[r0+1]+f[o+2]*f[r0+2]+f[o+3]*f[r0+3])<0?-1:1;for(k=0;k<4;k++)s[k]+=sg*f[o+k]}
    var l=Math.sqrt(s[0]*s[0]+s[1]*s[1]+s[2]*s[2]+s[3]*s[3])||1;
    inv[j*4]=-s[0]/l;inv[j*4+1]=-s[1]/l;inv[j*4+2]=-s[2]/l;inv[j*4+3]=s[3]/l}
  return{dur:c.dur,n:c.n,names:c.bones,f:f,inv:inv}}
function clipWeight(n){return /Hand(Thumb|Index|Middle|Ring|Pinky)/.test(n)?1:/Hand$/.test(n)?.8:/ForeArm$/.test(n)?1.4:/Arm$/.test(n)?1.3:/Shoulder$/.test(n)?1:1.2}
function clipAbs(n){return /Hand(Thumb|Index|Middle|Ring|Pinky)/.test(n)||/Hand$/.test(n)}
var _ca=new T.Quaternion(),_cb=new T.Quaternion(),_cc=new T.Quaternion(),_cd=new T.Quaternion();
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
try{var CC=window.__ARENA_CLIPS;if(CC)for(var k in CC)CLIPS[k]=decodeClip(CC[k])}catch(e){AG.clipError=String(e)}
var RBM={};
function loadRB(){
  var R=window.__ARENA_RB;if(!R)return Promise.resolve();
  return Promise.all(Object.keys(R).map(function(k){return parse(R[k]).then(function(r){RBM[k]=r}).catch(function(e){AG.rbError=String(e)})}))
    .then(function(){window.__ARENA_RB=null});
}
try{AG.useRB=localStorage.getItem("arenaRB")!=="0"}catch(e){AG.useRB=true}
parse(M.human).then(function(r){
  HUMAN=r;window.__ARENA_GLB=M=null;return loadRB();
}).then(function(){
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
      // formal look: dark suit (a hint of the AI's colour), dark trousers, no hat, a different hair colour per debater
      if(o.name==="Wolf3D_Outfit_Top"){m.map=null;m.color.set(0x161a2c).lerp(tint,.2)}
      if(o.name==="Wolf3D_Outfit_Bottom"){m.map=null;m.color.set(0x15171f)}
      if(o.name==="Wolf3D_Headwear")o.visible=false;
      var HAIR={chatgpt:0x6b4a32,gemini:0xb0652c,claude:0x3a3a3f,deepseek:0xa9a9ad,grok:0x2b2b2e,perplexity:0x8a5a3c,copilot:0x4a3b2e};
      if((o.name==="Wolf3D_Hair"||o.name==="Wolf3D_Beard")&&HAIR[id]!==undefined)m.color.set(HAIR[id]);
      if(o.name==="Wolf3D_Beard"&&(id==="gemini"||id==="chatgpt"))o.visible=false;
    }
    // realistic (PBR) twin of the toon material, switched by AG.setReal()
    var pb=src.clone();pb.userData={};
    if(m.map===null&&src.map){pb.map=null;pb.color.copy(m.color)}
    else if(!judge&&(o.name==="Wolf3D_Hair"||o.name==="Wolf3D_Beard"))pb.color.copy(m.color);
    pb.metalness=Math.min(pb.metalness||0,.1);pb.roughness=o.name==="Wolf3D_Outfit_Footwear"?.5:.62;
    pb.emissive=pb.emissive||new T.Color(0);pb.userData.base=pb.emissive.clone();
    o.userData.toon=m;o.userData.pbr=pb;
    o.material=AG.real?pb:m;o.castShadow=AG.real;I.mats.push(m,pb);
    if(o.morphTargetDictionary&&o.morphTargetDictionary.mouthOpen!==undefined)I.morphMeshes.push(o);
  });
  I.meshes=meshes;
  var B=function(n){return root.getObjectByName(n)};
  I.b={head:B("Head"),neck:B("Neck"),spine:B("Spine2"),spine1:B("Spine1"),spine0:B("Spine"),shL:B("LeftShoulder"),shR:B("RightShoulder"),
    eyeL:B("LeftEye"),eyeR:B("RightEye"),aL:B("LeftArm"),aR:B("RightArm"),fL:B("LeftForeArm"),fR:B("RightForeArm"),
    thL:B("LeftUpLeg"),thR:B("RightUpLeg"),cfL:B("LeftLeg"),cfR:B("RightLeg")}; // Left = +x side
  I.rest=Object.keys(I.b).filter(function(k){return I.b[k]}).map(function(k){return{b:I.b[k],q:I.b[k].quaternion.clone()}});
  I.eye={x:0,y:0,tx:0,ty:0,next:0,sway:0};
  if(CLIPS.talking){var tk=CLIPS.talking;
    I.cl={c:tk,t:Math.random()*tk.dur,w:0,lt:0,rate:.88+Math.random()*.3,bones:tk.names.map(function(n){return root.getObjectByName(n)}),wt:tk.names.map(clipWeight),abs:tk.names.map(clipAbs)}}
  // the avatar is in an A-pose: swing the arms down to the sides first (±~30°)
  I.preL=new T.Quaternion().setFromEuler(new T.Euler(0,0,-.53));
  I.preR=new T.Quaternion().setFromEuler(new T.Euler(0,0,.53));
  holder.scale.setScalar(1.1);holder.position.y=.1;
  return I;
}
/* ---------- Microsoft Rocketbox avatars (Biped rig "Bip01 ...", bone-driven face with eyelids) ---------- */
var RBMAP={judge:"Business_Male_04",chatgpt:"Business_Male_02",gemini:"Business_Female_01",claude:"Business_Male_01",deepseek:"Business_Female_04"};
var RBALT=["Business_Male_05","Business_Male_02","Business_Female_04","Business_Male_01"];
function rbName(id){
  var n=AG.alt&&AG.alt[id]&&RBM[AG.alt[id]]?AG.alt[id]:RBMAP[id];if(n&&RBM[n])return n;
  var h=0;for(var i=0;i<id.length;i++)h+=id.charCodeAt(i);
  var a=RBALT[h%RBALT.length];return RBM[a]?a:null;
}
var _m4=new T.Matrix4(),_m3=new T.Matrix3(),_nv=new T.Vector3(),_nq=new T.Quaternion();
/* put `bn` at its rest position plus an offset (x,y,z) given in the character's frame (+x = avatar's left, y up, z forward) */
function nudge(h,bn,x,y,z){
  if(!bn)return;
  bn.position.copy(bn.userData.rp);
  if(!x&&!y&&!z)return;
  bn.parent.updateWorldMatrix(true,false);
  h.getWorldQuaternion(_nq);_nv.set(x,y,z).applyQuaternion(_nq);
  _m4.copy(bn.parent.matrixWorld).invert();_m3.setFromMatrix4(_m4);_nv.applyMatrix3(_m3);
  bn.position.add(_nv);
}
function makeRB(id,col){
  var nm=rbName(id);if(!nm)return null;
  var I={kind:"human",rb:true,model:nm,mats:[],morphMeshes:[],topY:2.35};
  var root=L.SkeletonUtils.clone(RBM[nm].scene);
  var holder=new T.Group();holder.add(root);I.holder=holder;
  var meshes=[];root.traverse(function(o){if(o.isMesh)meshes.push(o)});
  meshes.forEach(function(o){
    var src=o.material,m=toon(src,null,null,"human");
    var pb=src.clone();pb.userData={};pb.emissive=pb.emissive||new T.Color(0);pb.userData.base=pb.emissive.clone();
    o.userData.toon=m;o.userData.pbr=pb;o.frustumCulled=false;
    o.material=AG.real?pb:m;o.castShadow=AG.real;I.mats.push(m,pb);
  });
  I.meshes=meshes;
  var N={};root.traverse(function(o){if(o.name)N[o.name.replace(/[\s_]+/g,"")]=o});
  var B=function(n){return N[n]||null};
  I.b={head:B("Bip01Head"),neck:B("Bip01Neck"),spine:B("Bip01Spine2"),spine1:B("Bip01Spine1"),spine0:B("Bip01Spine"),shL:B("Bip01LClavicle"),shR:B("Bip01RClavicle"),
    eyeL:B("Bip01LEye"),eyeR:B("Bip01REye"),hL:B("Bip01LHand"),hR:B("Bip01RHand"),aL:B("Bip01LUpperArm"),aR:B("Bip01RUpperArm"),fL:B("Bip01LForearm"),fR:B("Bip01RForearm"),
    thL:B("Bip01LThigh"),thR:B("Bip01RThigh"),cfL:B("Bip01LCalf"),cfR:B("Bip01RCalf")}; // Left = +x side
  if(!I.b.head||!I.b.aL||!I.b.aR||!I.b.fL||!I.b.spine)return null;
  I.rest=Object.keys(I.b).filter(function(k){return I.b[k]}).map(function(k){return{b:I.b[k],q:I.b[k].quaternion.clone()}});
  I.eye={x:0,y:0,tx:0,ty:0,next:0,sway:0};
  // relaxed fingers: bend every finger joint a little towards the palm (once; nothing else moves these bones)
  root.updateMatrixWorld(true);
  var curl=[];
  Object.keys(N).forEach(function(k){
    var m=/^Bip01([LR])Finger[1-4]\d?$/.exec(k),o=N[k];if(!m)return;
    var kid=o.children.filter(function(c){return c.isBone})[0],a=o.getWorldPosition(new T.Vector3());
    var dir=kid?kid.getWorldPosition(new T.Vector3()).sub(a):a.clone().sub(o.parent.getWorldPosition(new T.Vector3()));
    var axis=dir.normalize().cross(new T.Vector3(m[1]==="L"?-.7:.7,-.7,0)).normalize();
    curl.push([o,axis.applyQuaternion(o.getWorldQuaternion(new T.Quaternion()).invert())]);
  });
  curl.forEach(function(c){c[0].rotateOnAxis(c[1],.28)});
  // face bones: moved in the character frame every frame (blink, brows, mouth corners); the jaw is rotated
  var F={jaw:B("Bip01MJaw"),lidTL:B("Bip01LEyeBlinkTop"),lidBL:B("Bip01LEyeBlinkBottom"),lidTR:B("Bip01REyeBlinkTop"),lidBR:B("Bip01REyeBlinkBottom"),
    inL:B("Bip01LInnerEyebrow"),inR:B("Bip01RInnerEyebrow"),outL:B("Bip01LOuterEyebrow"),outR:B("Bip01ROuterEyebrow"),mid:B("Bip01MMiddleEyebrow"),
    cL:B("Bip01LMouthCorner"),cR:B("Bip01RMouthCorner"),upL:B("Bip01MUpperLip"),
    loL:B("Bip01MBottomLip"),bL:B("Bip01LMouthBottom"),bR:B("Bip01RMouthBottom"),chL:B("Bip01LCheek"),chR:B("Bip01RCheek")};
  Object.keys(F).forEach(function(k){if(F[k]&&k!=="jaw")F[k].userData.rp=F[k].position.clone()});
  var jawRest=F.jaw&&F.jaw.quaternion.clone();
  I.bl={next:1+Math.random()*3,start:-9};
  I.face=function(f,t,open,smile,h){
    var bl=I.bl;if(t>bl.next){bl.start=t;bl.next=t+2+Math.random()*4.5}
    var bt=t-bl.start,blink=bt<0?0:bt<.07?bt/.07:bt<.2?1-(bt-.07)/.13:0;
    blink=Math.max(blink,f.sad?.22:0,f.angry?.12:0);
    var vw=f.vw||0,vr=f.vr||0,vh=f.vh||0;   // lip shapes from the audio: wide, round, teeth together
    if(F.jaw){F.jaw.quaternion.copy(jawRest);delta(h,F.jaw,open*.45*(1-.5*Math.max(vh,vw*.5)),0,0)}   // from rest every frame, or the turn piles up
    var lift=(f.shocked?.007:0)+(f.thk?.003:0)+f.beat*.003;
    var inner=lift-(f.angry?.006:0)+(f.sad?.004:0),outer=lift+(f.angry?.002:0)-(f.sad?.004:0);
    var sm=smile-.12,mx=sm>0?sm*.007:sm*.005;
    var lt=-.0075*blink+(f.shocked?.002:0),lb=.0035*blink,ix=f.angry?.004:0;
    nudge(h,F.lidTL,0,lt,0);nudge(h,F.lidTR,0,lt,0);nudge(h,F.lidBL,0,lb,0);nudge(h,F.lidBR,0,lb,0);
    nudge(h,F.inL,-ix,inner,0);nudge(h,F.inR,ix,inner,0);nudge(h,F.outL,0,outer,0);nudge(h,F.outR,0,outer,0);nudge(h,F.mid,0,(inner+outer)/2,0);
    var cx=Math.max(0,sm)*.004*(1-vr)+vw*.006-vr*.008;
    nudge(h,F.cL,cx,mx,vr*.003);nudge(h,F.cR,-cx,mx,vr*.003);
    nudge(h,F.upL,0,open*.002+vw*.0015+vh*.0015,vr*.006);
    nudge(h,F.loL,0,-vw*.001-vh*.0015,vr*.006);
    nudge(h,F.bL,vw*.003-vr*.004,0,vr*.004);nudge(h,F.bR,-vw*.003+vr*.004,0,vr*.004);
    nudge(h,F.chL,0,vw*.002,0);nudge(h,F.chR,0,vw*.002,0);
  };
  // the suit is in a ~45° A-pose: lower the arms to ~10° from the body
  I.preL=new T.Quaternion().setFromEuler(new T.Euler(0,0,-.72));
  I.preR=new T.Quaternion().setFromEuler(new T.Euler(0,0,.72));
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
  var sit=c.sit?1:0;   // seated at the talk-show table: thighs forward, shins down, forearms resting towards the table
  if(sit){D(b.thL,-1.5,0,.06);D(b.cfL,1.5,0,0);D(b.thR,-1.5,0,-.06);D(b.cfR,1.5,0,0)}
  D(b.aL,lx-sit*.22,0,lz,I.preL);D(b.fL,-.16-sit*.85-Math.max(0,-lx)*.5-f.beat*.18+wob,0,0);
  D(b.aR,rx-sit*.22,0,rz,I.preR);D(b.fR,-.16-sit*.85-Math.max(0,-rx)*.5-f.beat*.18-wob,0,0);
  // --- wrists: small turns that follow the speech
  var wr=f.spk?.16+f.beat*.2:.02;
  D(b.hL,Math.sin(t*2.3+ph)*wr,Math.sin(t*1.7+ph)*wr,0);D(b.hR,Math.sin(t*2.1+ph+2)*wr,Math.sin(t*1.5+ph+1)*wr,0);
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
  var open=Math.max(0,Math.min(1,(c.mo-.15)/4))*.36;   // small natural opening (was saturating at ~.95 = monster mouth)
  var smile=f.happy?.9:f.angry?0:f.sad?0:f.spk?.2+f.beat*.15:.12+(f.win?.5:0);
  I.morphMeshes.forEach(function(o){var d=o.morphTargetDictionary,mi=o.morphTargetInfluences;
    mi[d.mouthOpen]=lerp(mi[d.mouthOpen]||0,open,.4);if(d.mouthSmile!==undefined)mi[d.mouthSmile]=lerp(mi[d.mouthSmile]||0,smile,.15)});
  if(I.face)I.face(f,t,open,smile,h);
  // --- mocap talking gestures: fade in while this person speaks, fade out when they stop
  var cl=I.cl;
  if(cl){
    var want=(f.spk&&!f.sad&&!f.thk)?1:0;
    cl.w=lerp(cl.w,want,want?.07:.05);
    var cdt=cl.lt?Math.min(.1,Math.max(0,t-cl.lt)):0;cl.lt=t;
    if(cl.w>.02){
      cl.t+=cdt*cl.rate*(1+(f.angry?.25:0)+f.beat*.3);
      var C=cl.c,n=C.n,pos=((cl.t%C.dur)/C.dur)*n,i0=Math.floor(pos)%n,i1=(i0+1)%n,kk=pos-Math.floor(pos),nb=cl.bones.length;
      for(var j=0;j<nb;j++){var bn=cl.bones[j];if(!bn)continue;
        var o0=(i0*nb+j)*4,o1=(i1*nb+j)*4,F=C.f;
        _ca.set(F[o0],F[o0+1],F[o0+2],F[o0+3]);_cb.set(F[o1],F[o1+1],F[o1+2],F[o1+3]);_ca.slerp(_cb,kk);
        if(cl.abs[j])bn.quaternion.slerp(_ca,cl.w*cl.wt[j]);          // hands + fingers: the mocap pose itself (relaxed, natural hand)
        else{                                                          // arms / spine: only the mocap motion around its mean, added on top
          _cd.set(C.inv[j*4],C.inv[j*4+1],C.inv[j*4+2],C.inv[j*4+3]);_cd.multiply(_ca);
          _cc.set(0,0,0,1).slerp(_cd,Math.min(1,cl.w*cl.wt[j]));bn.quaternion.multiply(_cc)}}
    }
  }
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
    var I=null;
    if(AG.useRB){try{I=makeRB(id,col)}catch(e){AG.rbError=String(e&&e.stack||e);I=null}}
    if(!I)I=makeHuman(id,col);
    I.inst=I;
    ["body","chest","head","aL","aR"].forEach(function(k){if(parts[k])parts[k].visible=false});
    if(parts.crown){g.add(parts.crown);parts.crown.position.set(0,I.topY,0)}
    g.add(I.holder);AG.inst.push(I);
    I.tick=function(c,f){try{humanTick(I,c,f)}catch(e){AG.tickError=String(e&&e.stack||e)}};
    return I;
  }catch(e){AG.error=String(e);return null}
};
/* A plain white skullcap (topi) on the head bone of the Rocketbox "Business_Male_05" body, so it follows every nod.
 * Numbers come from that model's bind pose: in the head-bone frame +x is up, the skull top is at x=.216, half width .089 (z), half depth ~.113 (y). */
AG.addCap=function(I,color){
  var h=I&&I.rb&&I.model==="Business_Male_05"&&I.b&&I.b.head;if(!h)return;
  var geo=new T.SphereGeometry(1,28,14,0,Math.PI*2,0,Math.PI*.46);geo.rotateZ(-Math.PI/2);   // dome with its pole pointing up the bone (+x)
  var tm=new T.MeshToonMaterial({color:color,gradientMap:gradient("human")}),pm=new T.MeshStandardMaterial({color:color,roughness:.85,metalness:0});
  tm.userData.base=tm.emissive.clone();pm.userData.base=pm.emissive.clone();
  var cap=new T.Mesh(geo,AG.real?pm:tm);cap.userData.toon=tm;cap.userData.pbr=pm;cap.frustumCulled=false;
  cap.scale.set(.085,.115,.088);cap.position.set(.14,.017,0);
  h.add(cap);I.meshes.push(cap);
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
