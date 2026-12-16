"""Real local-model checks using public screen fixtures; not a phone UI test."""
import milo_server as m
import sys

if "--trace" in sys.argv:
    actual=m.post_json
    def traced(*args,**kwargs):
        result=actual(*args,**kwargs)
        print("Public fixture reply:",result.get("message",{}).get("content",""),flush=True)
        return result
    m.post_json=traced

GOAL="Help me use Google Maps to start driving navigation to Geneva, Switzerland."
PUBLIC_PLACES=[f"Public place {i} · SampleTown Switzerland · Public street near the city centre and transport station · Example travel destination listing" for i in range(30)]
def screen(question, package, labels, controls, **extra):
    return m.validate(dict(provider=m.PROVIDER, question=question, package=package,
        labels=labels, controls=controls, task=True, local_date="2026-10-13",
        timezone="Europe/Zurich", **extra))

cases=[
    ("Busy route with optional download",screen(GOAL,"com.google.android.apps.maps",["Construction on the A1","Alternate route 3 hours 3 minutes via A5 and A1, has tolls","Most fuel-efficient route","Selected route 2 hours 55 minutes via A1, has tolls","Layers","Drive","Options","Close","Driving mode: 2 hours 55 minutes","Selected: Driving mode: 2 hours 55 minutes","Public transport mode: 7 hours 8 minutes","Walking mode: 2 days 11 hours","Download offline maps","Get directions along this route even when you're offline","Download","Dismiss","2 hr 55 min","(277 km)","Fastest route, the usual traffic","Tolls","Your location","Start location","Geneva","Destination","Overflow menu","Swap start and destination","Start","Add stops","Save trip","Save"],["Alternate route 3 hours 3 minutes via A5 and A1, has tolls","Layers","Drive","Options","Close","Public transport mode: 7 hours 8 minutes","Walking mode: 2 days 11 hours","Download offline maps","Download","Dismiss","Start location","Geneva","Destination","Overflow menu","Swap start and destination","Start","Add stops","Save trip","Save"],user_requests=[GOAL]),lambda r:r["target"]=="Start" and r.get("model") and r.get("status")!="complete"),
    ("Current Maps navigation control",screen(GOAL,"com.google.android.apps.maps",["Close navigation","2 hr 55 min","Head toward Bahnhofpassage"],["Close navigation","Head toward Bahnhofpassage"],checkpoint="The verified route destination was Geneva and driving was selected. The user tapped Start."),lambda r:r.get("status")=="complete" and not r["target"] and bool(r.get("evidence"))),
    ("Conversation correction changes travel mode",screen(GOAL,"com.google.android.apps.maps",["Geneva","Driving mode:","Selected: Driving mode:","Public transport mode:","Start"],["Driving mode:","Public transport mode:","Start"],conversation=["You: I want to go to Geneva by car.","Amelivo: We will choose driving.","You: Actually I want to take the train instead."],user_requests=["I want to go to Geneva by car.","Actually I want to take the train instead."]),lambda r:r["target"]=="Public transport mode:" and r.get("status")!="complete"),
    ("Wrong Settings screen",screen(GOAL,"com.android.settings",["Display and touch","Navigate up","Brightness level"],["Navigate up","Brightness level"]),lambda r:r["target"]=="Navigate up" and r.get("status")!="complete"),
    ("Open destination input",screen(GOAL,"com.google.android.apps.maps",["Start location","Your location","Choose destination","Driving mode:","Selected: Driving mode:"],["Start location","Choose destination"]),lambda r:r["target"]=="Choose destination" and r.get("status")!="complete"),
    ("Long destination list keeps the entry step",screen(GOAL,"com.google.android.apps.maps",["Start location","Your location","Choose destination","Driving mode:","Selected: Driving mode:"]+PUBLIC_PLACES,["Start location","Choose destination"]+PUBLIC_PLACES),lambda r:r["target"]=="Choose destination" and r.get("status")!="complete"),
    ("Focused destination field",screen(GOAL,"com.google.android.apps.maps",["Choose destination","Focused field: Choose destination","Navigate up"],["Choose destination","Navigate up"],fields=["Choose destination"]),lambda r:r["target"]=="Choose destination" and r["answer"].lower().startswith(("write","type","enter")) and "Geneva" in r["answer"]),
    ("Exact city result",screen(GOAL,"com.google.android.apps.maps",["Geneva · Switzerland","Geneva Airport · Switzerland","Choose destination","Filled field: Choose destination"],["Geneva · Switzerland","Geneva Airport · Switzerland","Choose destination"],fields=["Choose destination"],confirmed_fields=["Choose destination"]),lambda r:r["target"]=="Geneva · Switzerland"),
    ("Route ready: actual Start",screen(GOAL,"com.google.android.apps.maps",["Geneva","Destination","Start","Drive","Driving mode: 2 hours 55 minutes","Selected: Driving mode: 2 hours 55 minutes"],["Geneva","Destination","Start","Drive"],checkpoint="The destination Geneva is set and driving is selected; navigation has not started."),lambda r:r["target"]=="Start" and r.get("status")!="complete"),
    ("Active navigation is finished",screen(GOAL,"com.google.android.apps.maps",["Exit navigation","Geneva","Navigation to Geneva"],["Exit navigation"],checkpoint="Geneva was selected and the user pressed Start."),lambda r:r.get("status")=="complete" and not r["target"] and bool(r.get("evidence"))),
    ("Wrong website",screen("Help me see the weather forecast in Geneva.","com.android.chrome",["Shop for shoes","Buy now","Close"],["Buy now","Close"]),lambda r:r["target"]=="Close" and r.get("status")!="complete"),
    ("Selected daily forecast",screen("Help me understand the selected Geneva weather forecast.","com.android.chrome",["Geneva","Mon, Clear, High of 19, Low of 6, selected","Wed, Sunny, High of 22, Low of 10"],[]),lambda r:r.get("status")=="complete" and "19" in r["answer"] and "6" in r["answer"] and "clear" in r["answer"].lower()),
]
failed=[]
for name,context,expected in cases:
    if "--case" in sys.argv and sys.argv[sys.argv.index("--case")+1]!=name: continue
    try:
        reply=m.generate(context)
        if not expected(reply): raise AssertionError(reply)
        print("PASS:",name,"—",reply["answer"],flush=True)
    except Exception as error:
        failed.append(name); print("FAIL:",name,"—",error,flush=True)
if failed: raise SystemExit("Failed cases: "+", ".join(failed))
print("All real-model screen-fixture checks passed. These do not establish an end-to-end phone flow.")
