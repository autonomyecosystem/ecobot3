var VirtualJoystick	= function(opts)
{
	opts			= opts			|| {};
	this._container		= opts.container	|| document.body;
	this._strokeStyle	= opts.strokeStyle	|| 'cyan';
	this._stickEl		= opts.stickElement	|| this._buildJoystickStick();
	this._baseEl		= opts.baseElement	|| this._buildJoystickBase();
	this._mouseSupport	= opts.mouseSupport !== undefined ? opts.mouseSupport : false;
	this._stationaryBase	= opts.stationaryBase || false;
	this._baseX		= this._stickX = opts.baseX || 0
	this._baseY		= this._stickY = opts.baseY || 0
	this._limitStickTravel	= opts.limitStickTravel || false
	this._stickRadius	= opts.stickRadius !== undefined ? opts.stickRadius : 100
	this._useCssTransform	= opts.useCssTransform !== undefined ? opts.useCssTransform : false

	this._container.style.position	= "relative"
	this._container.appendChild(this._baseEl)
	this._baseEl.style.position	= "absolute"
	this._baseEl.style.display	= "none"
	this._container.appendChild(this._stickEl)
	this._stickEl.style.position	= "absolute"
	this._stickEl.style.display	= "none"
	this._pressed	= false;
	this._touchIdx	= null;
	if(this._stationaryBase === true){
		this._baseEl.style.display	= "";
		this._baseEl.style.left		= (this._baseX - this._baseEl.width /2)+"px";
		this._baseEl.style.top		= (this._baseY - this._baseEl.height/2)+"px";
	}
	this._transform	= this._useCssTransform ? this._getTransformProperty() : false;
	this._has3d	= this._check3D();
	var __bind	= function(fn, me){ return function(){ return fn.apply(me, arguments); }; };
	this._$onTouchStart	= __bind(this._onTouchStart	, this);
	this._$onTouchEnd	= __bind(this._onTouchEnd	, this);
	this._$onTouchMove	= __bind(this._onTouchMove	, this);
	this._container.addEventListener( 'touchstart'	, this._$onTouchStart	, false );
	this._container.addEventListener( 'touchend'	, this._$onTouchEnd	, false );
	this._container.addEventListener( 'touchmove'	, this._$onTouchMove	, false );
	if( this._mouseSupport ){
		this._$onMouseDown	= __bind(this._onMouseDown	, this);
		this._$onMouseUp	= __bind(this._onMouseUp	, this);
		this._$onMouseMove	= __bind(this._onMouseMove	, this);
		this._container.addEventListener( 'mousedown'	, this._$onMouseDown	, false );
		this._container.addEventListener( 'mouseup'	, this._$onMouseUp	, false );
		this._container.addEventListener( 'mousemove'	, this._$onMouseMove	, false );
	}
}
VirtualJoystick.prototype.destroy	= function(){
	this._container.removeChild(this._baseEl);
	this._container.removeChild(this._stickEl);
	this._container.removeEventListener( 'touchstart'	, this._$onTouchStart	, false );
	this._container.removeEventListener( 'touchend'		, this._$onTouchEnd	, false );
	this._container.removeEventListener( 'touchmove'	, this._$onTouchMove	, false );
	if( this._mouseSupport ){
		this._container.removeEventListener( 'mouseup'		, this._$onMouseUp	, false );
		this._container.removeEventListener( 'mousedown'	, this._$onMouseDown	, false );
		this._container.removeEventListener( 'mousemove'	, this._$onMouseMove	, false );
	}
}
VirtualJoystick.touchScreenAvailable	= function(){ return 'createTouch' in document ? true : false; }
;(function(destObj){
	destObj.addEventListener	= function(event, fct){
		if(this._events === undefined) this._events = {};
		this._events[event] = this._events[event] || [];
		this._events[event].push(fct);
		return fct;
	};
	destObj.removeEventListener	= function(event, fct){
		if(this._events === undefined) this._events = {};
		if( event in this._events === false ) return;
		this._events[event].splice(this._events[event].indexOf(fct), 1);
	};
	destObj.dispatchEvent = function(event){
		if(this._events === undefined) this._events = {};
		if( this._events[event] === undefined ) return;
		var tmpArray = this._events[event].slice();
		for(var i = 0; i < tmpArray.length; i++){
			var result = tmpArray[i].apply(this, Array.prototype.slice.call(arguments, 1));
			if( result !== undefined ) return result;
		}
		return undefined;
	};
})(VirtualJoystick.prototype);
VirtualJoystick.prototype.deltaX = function(){ return this._stickX - this._baseX; }
VirtualJoystick.prototype.deltaY = function(){ return this._stickY - this._baseY; }
VirtualJoystick.prototype.up = function(){
	if(!this._pressed) return false;
	var dx=this.deltaX(), dy=this.deltaY();
	if(dy>=0) return false;
	if(Math.abs(dx)>2*Math.abs(dy)) return false;
	return true;
}
VirtualJoystick.prototype.down = function(){
	if(!this._pressed) return false;
	var dx=this.deltaX(), dy=this.deltaY();
	if(dy<=0) return false;
	if(Math.abs(dx)>2*Math.abs(dy)) return false;
	return true;
}
VirtualJoystick.prototype.right = function(){
	if(!this._pressed) return false;
	var dx=this.deltaX(), dy=this.deltaY();
	if(dx<=0) return false;
	if(Math.abs(dy)>2*Math.abs(dx)) return false;
	return true;
}
VirtualJoystick.prototype.left = function(){
	if(!this._pressed) return false;
	var dx=this.deltaX(), dy=this.deltaY();
	if(dx>=0) return false;
	if(Math.abs(dy)>2*Math.abs(dx)) return false;
	return true;
}
VirtualJoystick.prototype._onUp = function(){
	this._pressed = false;
	this._stickEl.style.display = "none";
	if(!this._stationaryBase){
		this._baseEl.style.display = "none";
		this._baseX = this._baseY = this._stickX = this._stickY = 0;
	}
}
VirtualJoystick.prototype._onDown = function(x,y){
	this._pressed = true;
	if(!this._stationaryBase){
		this._baseX = x; this._baseY = y;
		this._baseEl.style.display = "";
		this._move(this._baseEl.style,(this._baseX-this._baseEl.width/2),(this._baseY-this._baseEl.height/2));
	}
	this._stickX = x; this._stickY = y;
	if(this._limitStickTravel){
		var dx=this.deltaX(), dy=this.deltaY(), r=this._stickRadius;
		if(dx> r) dx= r; if(dx<-r) dx=-r;
		if(dy> r) dy= r; if(dy<-r) dy=-r;
		this._stickX=this._baseX+dx;
		this._stickY=this._baseY+dy;
	}
	this._stickEl.style.display = "";
	this._move(this._stickEl.style,(this._stickX-this._stickEl.width/2),(this._stickY-this._stickEl.height/2));
}
VirtualJoystick.prototype._onMove = function(x,y){
	if(!this._pressed) return;
	this._stickX = x; this._stickY = y;
	if(this._limitStickTravel){
		var dx=this.deltaX(), dy=this.deltaY(), r=this._stickRadius;
		if(dx> r) dx= r; if(dx<-r) dx=-r;
		if(dy> r) dy= r; if(dy<-r) dy=-r;
		this._stickX=this._baseX+dx;
		this._stickY=this._baseY+dy;
	}
	this._move(this._stickEl.style,(this._stickX-this._stickEl.width/2),(this._stickY-this._stickEl.height/2));
}
VirtualJoystick.prototype._onMouseUp    = function(e){ return this._onUp(); }
VirtualJoystick.prototype._onMouseDown  = function(e){ e.preventDefault(); return this._onDown(e.clientX,e.clientY); }
VirtualJoystick.prototype._onMouseMove  = function(e){ return this._onMove(e.clientX,e.clientY); }
VirtualJoystick.prototype._onTouchStart = function(e){
	if(this._touchIdx!==null) return;
	if(this.dispatchEvent('touchStartValidation',e)===false) return;
	this.dispatchEvent('touchStart',e);
	e.preventDefault();
	var t=e.changedTouches[0];
	this._touchIdx=t.identifier;
	return this._onDown(t.pageX,t.pageY);
}
VirtualJoystick.prototype._onTouchEnd = function(e){
	if(this._touchIdx===null) return;
	this.dispatchEvent('touchEnd',e);
	var tl=e.changedTouches, i=0;
	for(;i<tl.length&&tl[i].identifier!==this._touchIdx;i++);
	if(i===tl.length) return;
	this._touchIdx=null;
	e.preventDefault();
	return this._onUp();
}
VirtualJoystick.prototype._onTouchMove = function(e){
	if(this._touchIdx===null) return;
	var tl=e.changedTouches, i=0;
	for(;i<tl.length&&tl[i].identifier!==this._touchIdx;i++);
	if(i===tl.length) return;
	e.preventDefault();
	return this._onMove(tl[i].pageX,tl[i].pageY);
}
VirtualJoystick.prototype._buildJoystickBase = function(){
	var c=document.createElement('canvas'); c.width=c.height=126;
	var ctx=c.getContext('2d');
	ctx.strokeStyle=this._strokeStyle;
	ctx.lineWidth=6; _rrect(ctx,23,23,80,80,10); ctx.stroke();
	ctx.lineWidth=2; _rrect(ctx,6,6,114,114,14);  ctx.stroke();
	return c;
}
function _rrect(ctx,x,y,w,h,r){
	ctx.beginPath();
	ctx.moveTo(x+r,y);
	ctx.lineTo(x+w-r,y);    ctx.arcTo(x+w,y,    x+w,y+r,    r);
	ctx.lineTo(x+w,y+h-r);  ctx.arcTo(x+w,y+h,  x+w-r,y+h,  r);
	ctx.lineTo(x+r,y+h);    ctx.arcTo(x,y+h,    x,y+h-r,    r);
	ctx.lineTo(x,y+r);      ctx.arcTo(x,y,      x+r,y,      r);
	ctx.closePath();
}
VirtualJoystick.prototype._buildJoystickStick = function(){
	var c=document.createElement('canvas'); c.width=c.height=86;
	var ctx=c.getContext('2d');
	ctx.beginPath(); ctx.strokeStyle=this._strokeStyle; ctx.lineWidth=6;
	ctx.arc(43,43,40,0,Math.PI*2,true); ctx.stroke();
	return c;
}
VirtualJoystick.prototype._move = function(style,x,y){
	if(this._transform){
		style[this._transform]=this._has3d?'translate3d('+x+'px,'+y+'px,0)':'translate('+x+'px,'+y+'px)';
	} else { style.left=x+'px'; style.top=y+'px'; }
}
VirtualJoystick.prototype._getTransformProperty = function(){
	var s=['webkitTransform','MozTransform','msTransform','OTransform','transform'];
	var el=document.createElement('p');
	for(var i=0;i<s.length;i++) if(null!=el.style[s[i]]) return s[i];
}
VirtualJoystick.prototype._check3D = function(){
	var prop=this._getTransformProperty();
	if(!prop||!window.getComputedStyle) return false;
	var map={webkitTransform:'-webkit-transform',OTransform:'-o-transform',msTransform:'-ms-transform',MozTransform:'-moz-transform',transform:'transform'};
	var el=document.createElement('div');
	el.style[prop]='translate3d(1px,1px,1px)';
	document.body.insertBefore(el,null);
	var val=getComputedStyle(el).getPropertyValue(map[prop]);
	document.body.removeChild(el);
	return null!=val&&val.length&&'none'!=val;
}
