package com.naldo.gamepad

/** Script (ES5, para WebViews antigos) que cria um controle "standard" virtual em navigator.getGamepads(). */
object GamepadJs {
    /** kind: 0 = Xbox, 1 = PlayStation, 2 = genérico */
    fun script(kind: Int): String = SCRIPT.replace("__ID__", when (kind) {
        1 -> "Wireless Controller (STANDARD GAMEPAD Vendor: 054c Product: 09cc)"
        2 -> "Generic Gamepad (STANDARD GAMEPAD Vendor: 0000 Product: 0000)"
        else -> "Xbox 360 Controller (STANDARD GAMEPAD Vendor: 045e Product: 028e)"
    })

    const val SCRIPT = """
(function(){
if(window.__gp)return;
var NB=17,btns=[],axes=[0,0,0,0],seen=false,i;
for(i=0;i<NB;i++)btns.push({pressed:false,touched:false,value:0});
function mk(){
  var b=[],k;
  for(k=0;k<NB;k++){var s=btns[k];b.push({pressed:s.pressed,touched:s.touched,value:s.value});}
  return {id:'__ID__',index:0,connected:true,
    mapping:'standard',timestamp:(window.performance&&performance.now)?performance.now():Date.now(),
    axes:axes.slice(0),buttons:b,vibrationActuator:null,hapticActuators:[]};
}
function getPads(){return seen?[mk(),null,null,null]:[null,null,null,null];}
function ov(n){
  try{Object.defineProperty(navigator,n,{value:getPads,configurable:true,writable:true});}
  catch(e){try{navigator[n]=getPads;}catch(e2){}}
}
ov('getGamepads');ov('webkitGetGamepads');
function announce(){
  seen=true;var ev;
  try{ev=new Event('gamepadconnected');}catch(e){ev=document.createEvent('Event');ev.initEvent('gamepadconnected',true,true);}
  ev.gamepad=mk();
  try{window.dispatchEvent(ev);}catch(e){}
}
window.__gp={s:function(b,a){
  var k;
  for(k=0;k<NB&&k<b.length;k++){var v=b[k];btns[k].value=v;btns[k].pressed=v>0.5;btns[k].touched=v>0;}
  for(k=0;k<4&&k<a.length;k++)axes[k]=a[k];
  if(!seen)announce();
}};
})();
"""
}
