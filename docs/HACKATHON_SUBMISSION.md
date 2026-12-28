# Ship Risk Radar: hackathon submission

**Candidate:** Subham Naskar
**Slides:** [Ship-Risk-Radar-Submission.pptx](Ship-Risk-Radar-Submission.pptx)

**In one sentence:** Ship Risk Radar shows ships on a live map, gives each one a risk score from 0 to 100, predicts when it will arrive, and
says why, so that a commodity trading company learns about a cargo delay while it can still act.

Contents: [1. Problem and solution](#1-problem-statement-and-proposed-solution) · [2. Rationale](#2-rationale) ·
[3. Technology stack](#3-technology-stack) · [4. Presentation](#4-powerpoint-presentation) · [5. Demo video script](#5-demo-video-script) ·
[AI usage](#ai-usage) · [Before you submit](#before-you-submit)

---

## 1. Problem Statement and Proposed Solution

### The problem

Ships are often late, and the companies that own the cargo often have no early warning.

- In October 2026 only **46.6%** of container ships arrived on time, the lowest figure since September 2022. A late ship was **6.3 days** late on
  average. ([Sea-Intelligence figures, reported by Container News](https://container-news.com/sea-intelligence-global-schedule-reliability-drops-3-7-pp-m-m-in-october-2026/))
- **Over 80%** of world trade travels by sea, and routes change suddenly: in May 2025 the tonnage through the Suez Canal was still 70% below 2023.
  ([UNCTAD](https://unctad.org/news/maritime-trade-under-pressure-growth-set-stall-2025))

The warning signs exist, but in six separate places: ship positions, weather, news, straits, port queues, and the arrival time that the crew
enters. Nobody can check six places for every cargo, every hour.

The 46.6% covers container ships only. Many commodities travel in bulk ships and tankers, so the figure shows how unreliable sea transport is. It
is not the delay rate of those ships.

### The proposed solution

Ship Risk Radar joins these signals for each ship and answers three questions on one screen:

| Question | Answer in the app |
|---|---|
| Which ship is in trouble? | A score from 0 to 100, shown as LOW, MEDIUM or HIGH on a live map |
| How late will it be? | A predicted arrival next to the arrival that the crew reported |
| Why? | One plain sentence, and the points of each of the seven factors |

When a ship turns HIGH, an alert appears. Users can also ask questions in plain words, such as "Which ships are predicted to arrive late?"

---

## 2. Rationale

### Purpose

Turn scattered public signals into one early warning that people can understand and check.

### Why a commodity trading company needs it

A trading company buys, finances and often hedges a cargo while it is still at sea. If the ship is late, the trade changes:

| A late ship can cause | What it means | What Ship Risk Radar adds | Where it could fit in Xceler |
|---|---|---|---|
| **Extra port cost** | Demurrage: the charterer pays a daily fee when the ship needs more port time than agreed | Port queue and arrival time, before the ship is there | Operations and logistics |
| **Price risk** | The hedge may end before the cargo arrives | Expected delay in hours for each ship | Risk analytics |
| **Later cash** | Payment and financing may have to wait | A predicted arrival date for the cash forecast | Treasury |
| **Missed delivery window** | The buyer may claim or renegotiate | An alert with the reason, in time to talk | Contracts and trading |

### Why it matters to a company like Xceler

- **Xceler knows the trade:** contract, hedge, invoice and cash. **Ship Risk Radar knows the ship:** position, dangers ahead and likely arrival.
  Together they can answer the real question: *which trade is at risk, by how much, and why?*
- Taomish describes Xceler as the place "where trade, risk and cash move as one". A late ship affects all three at once.
- Xceler says that it connects third-party systems and has a layer for alerts and tasks. A ship warning could arrive there as a task for the right desk.
- Taomish names palm oil among its markets. Indonesia and Malaysia are the big palm oil exporters, and most of the real ships that the app heard
  were near Malacca and Singapore, right beside them.

**Invented example:** a palm oil cargo to Nhava Sheva is predicted 15 hours late because of a storm. The operations desk warns the buyer and the
port agent, the risk desk checks the hedge date, and treasury moves the cash forecast. Without the warning, each of them finds out separately, and later.

**To be clear:** the fit with Xceler is my proposal. No connection has been built. A real one also needs a licensed ship feed, because the free Open
Waters AIS data may be shown but not passed on.

Sources: [Xceler trading and risk](https://xceler.ai/trading-risk-management.html), [Xceler treasury](https://xceler.ai/treasury-management.html),
[Taomish](https://taomish.com/), [Xceler product page](https://taomish.com/products/xceler),
[ZeroNorth on demurrage](https://www.zeronorth.com/blog/laytime-and-demurrage).

---

## 3. Technology Stack

| Part | Languages, frameworks and tools | Job |
|---|---|---|
| **Web app** | TypeScript, Angular 22, MapLibre (map), ECharts (charts), Optimus UI | Live map, alerts, dashboards, questions |
| **Backend** | Java 25, Spring Boot 4.2, Maven | Collects and cleans data, builds the factors, runs the scoring, serves the API |
| **ML service** | Python 3.13, FastAPI, LightGBM, scikit-learn, SHAP | Scores ships, predicts arrivals, flags odd movement |
| **Database** | PostgreSQL 18, PostGIS 3.6, Liquibase | Stores ships, positions, signals and scores |
| **Running it** | Docker Compose | One command starts everything |
| **Quality** | JUnit, WireMock, Testcontainers, pytest, Vitest, OpenAPI contracts, GitHub Actions workflow | 852 automated tests |

**Data sources:** Digitraffic and Open Waters AIS (ship positions), Open-Meteo (weather), GDACS (disasters), GDELT (news), IMF PortWatch (straits
and ports).

**AI inside the app:** LightGBM predicts the arrival and SHAP names the inputs that moved the prediction most. An Isolation Forest flags unusual
movement and never changes the score. The score itself comes from clear rules. Claude can write free answers, but this is optional, off by
default, and not tested with a real key.

---

## 4. PowerPoint Presentation

[Ship-Risk-Radar-Submission.pptx](Ship-Risk-Radar-Submission.pptx): 10 slides, with speaker notes.

| Asked for | Slides | Short answer |
|---|---|---|
| **Problem** | 2 | Ships are often late, and a trader with cargo on board carries the cost and the price risk |
| **Solution** | 3 | One map, one score, and the reason behind it |
| **Rationale** | 4 and 5 | Xceler knows the trade, Ship Risk Radar knows the ship |
| **Technology** | 6 | Four services, each with one clear job |
| **Approach** | 7 and 8 | Collect, clean and label, score, explain, warn. Rules set the score, AI predicts the arrival |
| **Outcome** | 9 and 10 | It already runs on about 2,500 real ships. Limits, next steps and AI use |

### Outcome in numbers

- **2,508 real ships** heard within 30 minutes on 28 December 2026, 1,466 of them near Malacca and Singapore.
- **5.6 hours** average arrival error, against 8.8 for the crew's own estimate and 8.9 for distance divided by speed. **This was measured on
  synthetic voyages only.** The accuracy on real voyages is not known yet.
- The map stays smooth with **10,000 test ships** (17 ms per frame).
- **852 automated tests** pass.

### Limits

- The weights of the seven factors are a design choice. They have not been compared with real delays.
- 13 known ports, no login, runs on one computer.

---

## 5. Demo Video Script

The email asks for a video of **5 to 10 minutes** that shows the solution really working. This script is planned for about **7 minutes**: speak
calmly, and give the viewer time to see each screen. The demo clicks were tried on 28 December 2026.

### Prepare

1. Close private windows, mails and notifications. Record only the browser window and your microphone, for example with the Windows Snipping Tool
   (screen recording) or OBS.
2. **Clip A, live ships:** run `start.bat --live` and wait about 10 minutes, so that ships come in. Record scene 2.
3. **Clip B, the story:** run `start.bat --offline`. Wait until **6 minutes** after "all healthy", then record scenes 3 to 7. By then the ship is
   HIGH, the port queue is there and the cyclone has appeared. Finish by minute 18, because after about 20 minutes the
   ship's risk drops again.
4. **Clip C, slides:** record scenes 1, 8 and 9 with the PowerPoint.
5. Join the clips in the order of the scenes, for example with Clipchamp.

The numbers on your screen can differ a little from the ones below. Read out what you see.

### Scenes

| # | Time | Show and click | Say |
|---|---|---|---|
| 1 | 0:00–0:55 | Slide 1, then slide 2, then slide 4 | "Hello, I am Subham Naskar, and this is Ship Risk Radar. In October 2026 fewer than half of all container ships arrived on time. For a commodity trading company, a late ship is not only a logistics problem. It can mean extra port fees, a hedge that ends too early, cash that comes later, and an unhappy buyer. A platform like Xceler knows the trade. My project knows the ship. Together they could tell a trader which trade is at risk, and why." |
| 2 | 0:55–1:45 | **Clip A.** Live map. Move the map to Singapore and Malacca. Then "Insights", "Coverage" | "This is the app with real ships. The positions come from public ship signals, called AIS. Many of them are near Singapore and Malacca, next to the big palm oil exporters Indonesia and Malaysia. The Coverage page shows honestly where we hear ships and where we do not. Real ships do not get into trouble on command, so I now switch to a demo with simulated ships. The label at the top always says so." |
| 3 | 1:45–2:40 | **Clip B.** Live map. Click the bell, then "SIM NORDIC LIGHT" | "The bell shows one alert. This simulated ship is on its way to Colombo, and its risk is HIGH, 73 out of 100. We do not only show a number. The app says why in one sentence: rough weather, with waves of 6.5 metres. Imagine that your cargo is on this ship. Without a warning, you may hear about the problem only when the ship does not arrive. Here you see it days before the planned arrival, while you can still call the buyer, the port agent or the bank." |
| 4 | 2:40–3:40 | The tab "Why", then the tab "Voyage" | "Here is every factor and its points: the strait is closed, there is a storm, and the ship suddenly slowed down. Clear rules make this score, so anyone can check it. The arrival comes from a machine learning model. The crew still reports the third of January. Our model expects the fourth, about 16 hours later. For a trader, those hours matter for the delivery window and the hedge. The app also says that the model learned from synthetic voyages." |
| 5 | 3:40–4:20 | Close the panel. "India view" in the bar at the bottom, then "Ports" | "Now the ports. Three simulated ships are waiting off Nhava Sheva, and its congestion went to 100 percent. We count the waiting ships ourselves, from their positions. A queue like this is where demurrage starts, the daily fee for extra port time. If the operations team sees the queue early, it can talk to the port agent and the ship owner before the ship gets there. Below, the same page shows the risk at the important straits and canals, such as Hormuz and Suez." |
| 6 | 4:20–5:00 | "Insights", "Ports at risk", choose the port Colombo | "This page is for the operations desk. It shows which ports expect ships at risk, and which ships will be late for each port. I choose Colombo, and there is our ship again, about 16 hours late. The treasury team could use the same date for its cash forecast. One click leads back to the ship and its reasons, so everyone in the company talks about the same facts." |
| 7 | 5:00–5:45 | "Ask", click "Which ships are predicted to arrive late?", then open "SQL" | "Not everyone wants a dashboard, so you can also just ask. The answer comes straight from the database. We show the SQL behind it. Every query is checked first and can only read, never change data. This matters in a trading company, where people must be able to trust and check a number. These known questions work without any language model, so the answers cannot be invented." |
| 8 | 5:45–6:25 | Slide 6, then slide 7 | "How does it work? The backend is Java with Spring Boot. It collects the signals and stores them in PostgreSQL. A Python service scores the ships and predicts the arrival. The map is built with Angular. Docker starts everything with one command, and more than 800 automated tests check it. If the Python service stops, the backend keeps scoring with the same rules. And every record keeps its origin, so simulated data can never look like real data." |
| 9 | 6:25–7:10 | Slide 10 | "What is not proven yet? The arrival model still has to learn from real voyages, and the weights of the score are my own choice. Next, I would test it with one trading desk and link each ship to its trade. I used Claude Code as an AI tool. It wrote most of the code, and I gave the idea, the requirements and the rules, and approved each plan. Thank you for watching." |

**Check scene 9 before you record:** the part about your own work must be true, and in your own words.

### If something goes wrong

- **No alert on the bell:** wait one more minute. If the ship is no longer HIGH, run `start.bat --offline` again. The story starts over.
- **You make a mistake while speaking:** pause, repeat the sentence, and cut the mistake later.
- **Few live ships in clip A:** wait a few more minutes. Live ships need internet, and `OPENWATERS_CONTACT` set in `.env`.

---

## AI usage

The rules allow AI tools and ask for the tools, their purpose, how much they were used, and your own contribution.

| | |
|---|---|
| **Tool** | Claude Code (Anthropic) |
| **Purpose** | Planning, code, tests, documents, slides and this text |
| **Extent** | High: it wrote most of the code, tests and documents |
| **My contribution** | *Draft, please correct:* the idea, the requirements for each phase, the technology choices and rules in my briefs, the review and approval of each plan, and the decision to use live ship data |

**Be ready to explain any part of the project**, because the next round is an in-person technical presentation.

---

## Before you submit

- [ ] **Check the deadline today.** The email says 29 December **2027**, but the presentations are in January **2027**. It probably means **29 December
      2026**.
- [ ] Put "My contribution" in your own words here, on slide 10 and in scene 9. Delete the reminder in the notes of slide 10.
- [ ] Record the video, 5 to 10 minutes, and watch it once from start to end.
- [ ] Upload the PowerPoint and the video to Google Drive. Set both to "Anyone with the link – Viewer".
- [ ] Open the link in an Incognito window, then send it through the Hackathon Submission Form.
