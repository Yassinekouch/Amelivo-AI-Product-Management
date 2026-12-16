"""Public-request checks through the actual local model; no phone action execution."""
import milo_server as m

apps=[{"package":"com.google.android.apps.maps","name":"Maps"},{"package":"com.google.android.calendar","name":"Calendar"},{"package":"com.android.chrome","name":"Chrome"},{"package":"com.google.android.deskclock","name":"Clock"}]
cases=[("Drive to Geneva","Help me go to Geneva, Switzerland by car.",lambda p:p["app_package"]==apps[0]["package"] and not p["url"] and not p["clarification"]),
       ("Today's weather","Show me today's weather forecast in Geneva.",lambda p:(bool(p["url"]) or p["app_package"]==apps[2]["package"]) and not p["clarification"]),
       ("Calendar reminder","Create an event called Coffee with Alex tomorrow at 10 am for 30 minutes, with a reminder 15 minutes before.",lambda p:p["app_package"]==apps[1]["package"] and not p["url"] and not p["clarification"])]
for name,goal,expected in cases:
    plan=m.plan_task({"provider":m.PROVIDER,"goal":goal,"apps":apps,"conversation":["You: "+goal]})
    assert expected(plan),(name,plan)
    print("PASS:",name,"—",plan["app_package"],plan["url"],flush=True)
print("App selection passed; this does not prove task completion inside those apps.")
