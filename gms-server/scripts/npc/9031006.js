// Default locale for @artisan boss. Routes, eligibility and party creation live in S9.
var hall=Java.type("org.gms.server.artisan.ArtisanBossHall");
var rows=[
    ["BALROG_NORMAL",0,"Balrog","Normal"],
    ["ZAKUM",0,"Zakum","Normal","Quests 100200 / 100201 and #t4001017#."],
    ["HORNTAIL",0,"Horntail","Normal","Transformation or #t4001086#."],
    ["PINKBEAN",0,"Pink Bean","Normal"],
    ["SCARGA",0,"Scarlion & Targa","Joint","Leader needs #t4032246#."],
    ["PAPULATUS",1,"Papulatus","Normal","Finish the clock tower story first."],
    ["LATANICA",1,"Captain Latanica","Normal","Leader needs #t4000381#."],
    ["AKAYRUM",2,"Arkarium","Normal"],
    ["VONBON",2,"Von Bon","Normal"],
    ["PIERRE",2,"Pierre","Normal"],
    ["CQ",2,"Crimson Queen","Normal"],
    ["VELLUM",2,"Vellum","Normal"],
    ["BALROG_EASY",0,"Balrog","Easy"]
];
var phase, group, selected, actions;
function menu(next) { phase=next;actions={}; }
function link(id,text) { actions[id]=true;return "#L"+id+"##b"+text+"#k#l\r\n"; }
function end(text) { phase="end";if(text) cm.sendOk(text);cm.dispose(); }
function street(p) { return p.getMapId()===910001000 && p.isAlive() && p.getEventInstance()==null; }
function start() {
    menu("home");
    selected=-1;
    cm.sendSimple("#eBoss Hall#n\r\n"+link(10,"Expeditions")+link(11,"Party bosses")+
        link(12,"Temple and Root Abyss")+link(5,"My match and party"));
}
function list() {
    menu("list");
    var s="";
    for(var i=0;i<rows.length;i++) if(rows[i][1]===group) s+=link(100+i,matchTitle(rows[i][0]));
    cm.sendSimple(s+link(99,"Back to hall"));
}
function detail() {
    menu("detail");
    var p=cm.getPlayer(), row=rows[selected], a=hall.inspect(p,row[0]);
    if (!a || a.length!==9) { end("Check your current activity and try again.");return; }
    var s="#e"+matchTitle(row[0])+"#n\r\nLv."+a[0]+"+   "+a[1]+" to "+a[2]+" players\r\n";
    if(a[3]>0) s+="Remaining today "+a[4]+"/"+a[3]+"\r\n";
    if(row[4]) s+=row[4]+"\r\n";
    if(a[6]>1) s+="Accept quest 30027 and finish the story first.\r\n";
    if(!street(p)) s+="Visit Ardentmill to travel or find a party.\r\n";
    else if(!a[5] || p.getLevel()<a[0] || (a[3]>0 && !a[4])) s+="Unavailable on this channel or conditions not met.\r\n";
    else s+=link(45,"Recruit or find a party")+link(40,"Visit entrance");
    cm.sendSimple(s+link(98,"Boss list")+link(99,"Back to hall"));
}
var matchTicket=0, matchPage=0, offers=[], leavePartyId=0;
function matchApi() { return Java.type("org.gms.server.artisan.ArtisanBossMatch"); }
function matchName(value) {
    return String(value).replace(/[#\x00-\x1f]/g, "");
}
function matchNotice(value) {
    var labels={WAITING:"You can close this window. Check My match to return.",
        PAIRED:"You must both confirm to form a party.",CONFIRMED:"Confirmed. Waiting for your partner.",
        CANCELLED:"Match cancelled. Existing party unaffected.",JOINED:"Party formed. Recruit another member or visit the entrance to register.",
        CHANGED:"Could not join. If a party was created, recruit again or leave.",STALE:"Request expired or changed. Please refresh.",
        GATE:"Check level, quests, tickets, daily entries and party space for everyone.",
        BUSY:"Stay in Ardentmill on the same channel. Leave other activities or trades. Only solo players can apply."};
    return labels[String(value)] || "Unavailable. Please try again.";
}
function matchTitle(code) {
    for (var i=0;i<rows.length;i++) if (rows[i][0]===String(code)) return rows[i][2]+" · "+rows[i][3];
    return "";
}
function matchScreen(note, mine) {
    var p=cm.getPlayer(), api=matchApi(), state=api.status(p);
    menu("match");
    matchTicket=0;
    offers=[];
    var s="#eBoss parties · This channel#n\r\n"+(note?"#d"+note+"#k\r\n":"");
    if (state.length) {
        matchTicket=Number(state[2]);
        s+=matchTitle(state[1])+"   "+state[3]+" sec\r\n"+
            (String(state[0])==="APPLY"?"Waiting for an eligible leader.\r\n":
            "Leader "+matchName(state[4])+" Lv."+state[5]+" "+state[6]+"/6 members\r\n");
        if (state[7]) {
            s+="Applicant "+matchName(state[7])+" Lv."+state[8]+"\r\n";
            if (String(state[0])==="PAIR") {
                s+=String(state[9])==="1"?"Your partner confirmed.\r\n":"Both must confirm.\r\n";
                s+=link(53,"Confirm this party");
            } else s+=String(state[0])==="COMMIT"?"Forming party...\r\n":"Waiting for your partner.\r\n";
        } else if (String(state[0])!=="APPLY") s+=String(state[0])==="AUTO"?"Finding a party...\r\n":"Looking for a member...\r\n";
        s+=link(52,"Refresh status");
        if (String(state[0])!=="COMMIT") s+=link(54,"Cancel match and keep party");
    } else if (api.reserved(p)) {
        s+="Your leader is recruiting. Ask them to cancel or leave with the party controls.\r\n";
    } else {
        if (mine || selected<0) s+="No current match. Choose a boss to start.\r\n";
        else if (street(p)) {
            var code=rows[selected][0];
            s+=matchTitle(code)+"\r\n";
            if (!p.getParty() || p.isPartyLeader()) {
                s+="Queue for 3 minutes. Both must confirm within 30 seconds.\r\n";
                s+=link(50,"Recruit as leader")+link(51,"Auto match with assigned leader");
                if (!p.getParty()) {
                    offers=api.browse(p,code);
                    if (matchPage*4>=offers.length) matchPage=0;
                    if (!offers.length) s+="No party available yet.\r\n";
                    for(var i=matchPage*4;i<Math.min(offers.length,matchPage*4+4);i++) {
                        var team=offers[i];
                        s+=link(200+i%4,"Apply to "+matchName(team[4])+" Lv."+team[5]+" "+team[6]+"/6");
                    }
                    if(matchPage>0) s+=link(55,"Previous page");
                    if((matchPage+1)*4<offers.length) s+=link(56,"Next page");
                }
                s+=link(52,"Refresh list");
            } else s+="Only the party leader can recruit.\r\n";
        } else s+="Visit Ardentmill to match.\r\n";
        if (p.getParty() && street(p)) s+=link(57,"Leave current party");
    }
    s+="No warp, registration or charge. Changing party, leaving Ardentmill or changing channel cancels the match.\r\n";
    if(selected>=0) s+=link(97,"Boss details");
    cm.sendSimple(s+link(99,"Back to hall"));
}
function matchAction(key) {
    var p=cm.getPlayer(), api=matchApi();
    if (key===57) {
        if(!p.getParty()) { matchScreen("",true);return; }
        leavePartyId=p.getParty().getId();
        phase="leave";
        cm.sendYesNo("Leave this party? Leadership will pass to another member. Solo parties will close.");
        return;
    }
    if (key===55 || key===56) matchPage+=key===55?-1:1;
    var result="";
    if (key===53 || key===54) {
        result=matchNotice(key===53?api.confirm(p,matchTicket):api.cancel(p,matchTicket));
    } else if(key===50 || key===51 || key>=200) {
        var mode=key===50?"POST":key===51?"AUTO":"JOIN";
        var id=mode==="JOIN"?Number(offers[matchPage*4+key-200][2]):0;
        var text=Java.to(["Match found. Refresh or open @artisan boss > My match within 30 seconds to confirm.",
            "Match ended. Any party created is kept. Recruit again or leave.",
            "Party formed. Visit the entrance to register.",
            "Your partner confirmed. Refresh or open @artisan boss > My match."],"java.lang.String[]");
        result=matchNotice(api.request(p,rows[selected][0],mode,id,text));
    }
    matchScreen(result,selected<0);
}
function action(mode,type,selection) {
    if(phase==="end") return;
    if(mode!==1) { end();return; }
    try {
        if(phase==="leave" || phase==="travel") {
            var leave=phase==="leave";
            phase="end";
            if(type!==1) { end();return; }
            if(leave) {
                end(matchApi().leave(cm.getPlayer(),leavePartyId)?"You left the party.":"Party or activity changed.");
                return;
            }
            var map=hall.destination(cm.getPlayer(),rows[selected][0]);
            if(map<=0) { end("Check your eligibility and try again.");return; }
            end();cm.warp(map,0);
            return;
        }
        if(type!==4 || !actions[selection]) { end();return; }
        if(selection===99) start();
        else if(selection===5) matchScreen("",true);
        else if(selection===98) list();
        else if(selection===97) detail();
        else if(phase==="home") { group=selection-10;list(); }
        else if(phase==="list") { selected=selection-100;detail(); }
        else if(phase==="match") matchAction(selection);
        else if(phase==="detail" && selection===45) { matchPage=0;matchScreen("",false); }
        else if(phase==="detail" && selection===40) {
            phase="travel";
            cm.sendYesNo("Travel alone to the entrance? This will not register your party or use an entry.");
        } else end();
    } catch(err) { end("Unable to check your boss party. Please reopen the hall."); }
}
