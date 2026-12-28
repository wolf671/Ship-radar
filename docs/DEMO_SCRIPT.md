# Demo script (3 minutes)

The offline demo needs no internet: ships, storms and queues are made up, and the rest was recorded. Every start tells the same story, on a
database of its own. Live data that you collected stays untouched.

## Before the demo

1. **Once, on good Wi-Fi, the day before:** run `start.bat`. It downloads and builds everything.
2. **Four minutes before you talk:** run `start.bat --offline` (Mac and Linux: `./start.sh --offline`). It takes less than a minute and
   opens the map. Leave this page open, so that the bell keeps the alert with its reason.
3. Close other programs that use a lot of memory. Set the browser zoom so that the last row can read it.

| Minute after "all healthy" | What happens |
|---|---|
| about 1 | SIM NORDIC LIGHT slows down in a storm before Bab el-Mandeb and turns HIGH. A message appears for 15 seconds, and the bell shows 1 |
| about 3 | Three ships drop anchor off Nhava Sheva. Its congestion goes to 100% |
| about 5 | A cyclone appears near Colombo |

**Start talking 3 minutes after "all healthy".** The bell then shows the alert, and the other two events happen while you talk. Each event
comes up to 10 seconds after its minute. The map and "Signals" follow within 15 seconds, "Insights" within a minute.

## Talk track and click path

| Time | Click | Say |
|---|---|---|
| 0:00 | Live map | "A delayed ship costs its customers money, and they often learn of it when it is too late. Ship Risk Radar watches every ship and warns early. The label at the top says it: some of these ships are simulated." |
| 0:20 | The bell, then the ship's name | "This ship just turned HIGH. We do not only show a number. Here is why: the strait is closed, the waves are 6.5 metres, and it dropped to 3 knots." |
| 0:45 | The tabs "Why" and "Voyage" | "The crew still reports its old arrival. Our model expects it many hours later and names the reasons. It was trained on synthetic voyages, and the panel says so. These ships live on a clock that runs ten times faster, so that you see them move." |
| 1:05 | "India view" in the dock, then "Ports" | "Three ships just dropped anchor off Nhava Sheva. We count them in the position data ourselves, and the congestion went to 100%." |
| 1:30 | "Insights", "Ports at risk", choose Colombo | "The planner in the port sees which ships arrive late, and goes from there to the ship." |
| 1:55 | "Ask", "Which ships are predicted to arrive late?" | "Everybody else just asks. The question becomes SQL, which is checked before it runs, as a user who can only read. We show the SQL." |
| 2:25 | "Live map", "India view" | "And now a cyclone near Colombo, on the way of our late ship." |
| 2:40 | The menu on the right, "About" | "Every record says where it comes from: live, recorded, simulated or synthetic. The same app runs on live ships around Finland. Next we train on real arrivals." |

## If something goes wrong

- **No Wi-Fi:** nothing changes. `--offline` contacts nobody.
- **You talked too long, or want to repeat it:** run `start.bat --offline` again. The story starts over. After about 20 minutes the slow ship goes
  back to MEDIUM: for 3 hours on its own clock it has been slow, so that is no longer a sudden drop.
- **ml is down:** scores continue with the rules in backend. The panel then says `RULE_FALLBACK`. This is also a good thing to show:
  `docker compose stop ml`.
- **Docker does not start:** show the screenshots in the [README](../README.md).

## Questions to expect

- **How accurate is it?** Nobody knows yet for real ships. The weights are our own choice, and the arrival model learned from synthetic voyages. The
  page "Insights" compares predictions with real arrivals as they come in.
- **Live data?** `start.bat --live`: real ships around Finland from Digitraffic, and near India and the main chokepoints from Open Waters AIS when
  `OPENWATERS_CONTACT` is set. It needs internet. The page "Coverage" shows how many ships are heard where.
- **Does an AI decide?** No. Rules make the score. An LLM is optional, off in this demo, and never changes a score.

Go back to your own data with `start.bat`.
