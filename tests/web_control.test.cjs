const {test} = require('node:test');
const assert = require('node:assert/strict');
const RobotControl = require('../assets/control.js');
let calls;
class FakeXHR {
  open(method,url){ this.url=url; }
  send(){ calls.push(this); }
  reply(code,body){ this.status=code;this.responseText=body;this.onload(); }
}
global.XMLHttpRequest=FakeXHR;
function connected(){
  calls=[];const states=[];const robot=new RobotControl(s=>states.push(s));robot.claim();
  calls.shift().reply(200,'OK;sid=12345678;seq=0;protocol=2');return {robot,states};
}
test('release supersedes queued movement; STOP has its own sequence',()=>{
  const {robot}=connected();robot.move(0,90);const first=calls.shift();
  robot.move(50,90);robot.move(0,0);robot.move(20,80);
  assert.equal(calls.length,0);first.reply(200,'ACK;seq=1');
  assert.match(calls[0].url,/x=0&y=0&seq=2/);
  calls.shift().reply(200,'STOP;seq=2');assert.equal(calls.length,0);
  robot.move(0,50);assert.match(calls[0].url,/seq=3/);
});
test('late ACK after hard stop cannot revive pending motion',()=>{
  const {robot}=connected();robot.move(0,99);const first=calls.shift();robot.move(20,80);
  robot.halt();assert.match(calls[0].url,/^\/S\?/);
  first.reply(200,'ACK;seq=1');assert.equal(robot.sid,'');assert.equal(robot.pending,null);
  assert.equal(calls.length,1);
});
test('malformed ACK and HTTP errors fail closed',()=>{
  for(const [code,body] of [[200,'garbage'],[200,'ACK;seq=2'],[500,'ACK;seq=1'],[409,'OLD;seq=1']]){
    const {robot}=connected();robot.move(20,90);calls.shift().reply(code,body);
    assert.equal(robot.sid,'');assert.match(calls[0].url,/^\/S/);
  }
});
test('locked observer never emits heartbeat motion or automatic emergency stop',()=>{
  calls=[];const robot=new RobotControl();robot.claim();calls.shift().reply(423,'LOCKED');
  robot.move(0,0);robot.move(10,30);robot.halt();assert.equal(calls.length,0);
});
test('each browser tab gets a separate identity',()=>{
  assert.notEqual(new RobotControl().cid,new RobotControl().cid);
});
