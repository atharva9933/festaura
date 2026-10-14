# FestAura — Complete Feature Blueprint
### All Three Domains + Multi-College Inter-Fest System

---

## 🌟 What Makes FestAura Different From Any Existing Project

Most college fest projects are just **registration forms with a database.**
FestAura introduces **3 intelligent layers** no existing student project has combined:

| Layer | Domain | What It Introduces |
|---|---|---|
| 👁️ **FestAura Vision** | Image Processing | Face recognition entry — no QR, no ID card needed |
| 🤖 **FestAura Mind** | Machine Learning | AI recommends events to each participant personally |
| 📊 **FestAura Pulse** | Data Science | Live analytics dashboard — real-time fest intelligence |

---

## 👥 User Roles in FestAura

Since it covers **multiple colleges & inter-college fests:**

| Role | Who | What They Do |
|---|---|---|
| **Super Admin** | Fest core committee | Creates fest, manages all colleges, sees all analytics |
| **College Coordinator** | Each participating college's rep | Registers their college, manages their participants |
| **Event Manager** | Individual event in-charge | Manages one event — registrations, results, certificates |
| **Participant** | Student from any college | Registers, gets recommendations, tracks their schedule |
| **Judge / Volunteer** | External or internal | Assigned to specific events, submits scores |
| **Sponsor / Viewer** | Company sponsor | View-only analytics dashboard — sees reach & footfall |

---

## 🔥 Features Introduced — Full List

---

### BLOCK 1 — Core Fest Management (Base System)

#### Feature 1 — Multi-College Registration Portal
- Each college registers as an entity with:
  - College name, city, affiliation, coordinator contact
  - Logo upload
  - Maximum participant limit per event
- Participants register under their college
- College-wise participant count tracked in real time
- **New vs existing:** Most projects handle one college only — FestAura handles unlimited colleges with hierarchy

#### Feature 2 — Event Lifecycle Management
- Create events with:
  - Name, category (Technical / Cultural / Sports / Literary)
  - Date, time, venue, max participants
  - Solo / Duo / Team (min–max team size)
  - Entry fee (paid or free)
  - Rulebook PDF upload
- Event status flow:

```
Draft → Published → Registration Open
→ Registration Closed → Ongoing → Results Declared → Closed
```

- Each status change triggers automatic email to all registered participants

#### Feature 3 — Smart Team Formation Assistant
- Participant says "I need 2 more members for Roborace from any college"
- System shows available participants from other colleges who registered interest
- Participants can send team join requests
- **New vs existing:** No college fest system offers cross-college team matching

#### Feature 4 — Dynamic Schedule Builder
- Drag-and-drop event schedule across venues and time slots
- Conflict detection — flags if two events clash at same venue
- Auto-generates printable schedule PDF
- Participant gets personalized schedule (only their registered events)
- Schedule changes push notification via email instantly

#### Feature 5 — QR-Based Entry Pass
- Every registered participant gets unique QR code via email
- QR encodes: participant ID, college, registered events
- Volunteer scans QR at venue gate → instant validation
- Prevents duplicate entry, unregistered entry
- Entry log maintained with timestamp

---

### BLOCK 2 — 👁️ FestAura Vision (Image Processing Domain)

#### Feature 6 — Face Recognition Entry System ⭐ CORE INNOVATION
- During registration, participant uploads a clear face photo
- System stores face encoding using **OpenCV Java bindings**
- At event entry gate: webcam captures live face
- System matches against registered participants database
- If matched → green light, entry granted, attendance marked
- If unmatched → red alert, volunteer notified
- **Why it's new:** Completely eliminates QR codes, ID cards, and manual checking
- **Tech used:** OpenCV 4.x with Java, JavaFX webcam integration

#### Feature 7 — Auto ID Card Generation with Photo
- Participant uploads photo during registration
- System auto-generates digital ID card (PNG/PDF) with:
  - Participant name, college, ID number
  - Registered events list
  - QR code + face photo embedded
  - FestAura branding and fest logo
- Sent to participant email automatically
- **Tech used:** Java2D / iText7 for card generation

#### Feature 8 — Photo Validation on Upload
- When participant uploads registration photo:
  - OpenCV checks: is a face detected?
  - Is the image clear (not blurry)?
  - Is it a front-facing photo?
- If not → rejects with message "Please upload a clear front-facing photo"
- Prevents blurry/invalid photos from breaking face recognition later
- **New vs existing:** No student project validates uploaded photos

---

### BLOCK 3 — 🤖 FestAura Mind (Machine Learning Domain)

#### Feature 9 — AI Event Recommendation Engine ⭐ CORE INNOVATION
- When participant logs in, system recommends events using:
  - **Their past participation history** (which events they joined before)
  - **Their college's popular events** (what students from their college usually join)
  - **Similar participant behavior** (collaborative filtering — "people like you joined X")
- Shows: "🎯 Recommended for You" section on participant dashboard
- Algorithm: **K-Nearest Neighbors (KNN)** using Weka Java library — no Python needed
- **Why it's new:** No fest management system offers personalized event recommendations

#### Feature 10 — No-Show Prediction Engine
- Before event day, system predicts:
  - Which registered participants are likely to NOT show up
  - Based on: registration timing, college distance, past no-show history
  - Algorithm: **Decision Tree classifier** (Weka)
- Event manager sees: "Expected attendance: 67 out of 90 registered"
- Allows organizers to open waitlist spots proactively
- **Why it's new:** Solves a real problem — events are always overbooked or underbooked

#### Feature 11 — Participant Interest Clustering
- Groups all participants into interest clusters:
  - Tech Enthusiasts, Cultural Stars, All-Rounders, Sports Focused
- Uses **K-Means clustering** (Weka)
- Helps organizers:
  - Target WhatsApp/email campaigns to right group
  - Plan events for next year based on dominant interest cluster
- Visualized as colorful bubble chart on analytics dashboard

#### Feature 12 — Sponsor ROI Estimator
- When a sponsor views the dashboard, ML model estimates:
  - Expected social media reach based on participant college count
  - Expected footfall range (min–max) with confidence %
  - "Your brand will be seen by ~2,400 participants from 18 colleges"
- Based on historical fest data (seeded sample data for demo)
- **Why it's new:** Sponsors actually pay more when you show them data-backed reach estimates

---

### BLOCK 4 — 📊 FestAura Pulse (Data Science Domain)

#### Feature 13 — Live Analytics Dashboard ⭐ CORE INNOVATION

Real-time updating dashboard showing:

```
┌─────────────────────────────────────────────────────┐
│  Total Registrations: 1,247    Colleges: 23         │
│  Events Running Now: 4         Entry Rate: 73%      │
├──────────────────┬──────────────────────────────────┤
│ Registrations    │  College-wise Participation      │
│ per Hour (graph) │  (horizontal bar chart)          │
├──────────────────┼──────────────────────────────────┤
│ Event-wise       │  Category Split                  │
│ Footfall         │  (pie chart — Tech/Cultural etc) │
├──────────────────┴──────────────────────────────────┤
│  Live Feed: "Rohan from PICT just checked in at     │
│  CodeBlitz" (scrolling ticker)                      │
└─────────────────────────────────────────────────────┘
```

#### Feature 14 — Registration Trend Analysis
- Graph of registrations over time (hour by hour, day by day)
- Peak registration time identified automatically
- Compares: "Registration pace is 34% faster than last year"
- Helps organizers know when to send reminder emails for maximum impact

#### Feature 15 — College Performance Leaderboard
- Live ranking of colleges by:
  - Number of events won
  - Total points scored
  - Participation breadth (events entered across categories)
- Updates in real time as results are entered
- Displayed on a public screen at fest venue (read-only view)
- **This is the most visually exciting feature for viva demo**

#### Feature 16 — Event Heatmap by Time & Venue
- Which venue is most crowded at which time?
- Color-coded grid: venue × time slot → footfall intensity
- Red = overcrowded, Green = comfortable, Blue = empty
- Helps organizers redistribute events if one venue is overwhelmed

#### Feature 17 — Post-Fest Feedback Analytics
- Participants submit 5-star ratings + comments per event
- System calculates:
  - Average rating per event
  - Word frequency from comments (basic keyword count)
  - Most praised vs most criticized events
- Generates **Post-Fest Summary Report PDF** for management

#### Feature 18 — Revenue & Sponsorship Dashboard
- Total registration fee collected (event-wise + overall)
- Sponsor contribution tracking
- Expense vs revenue comparison
- Break-even analysis: "Fest needs ₹45,000 more to cover costs"

---

### BLOCK 5 — Communication & Automation

#### Feature 19 — Automated Email Notification System

All these emails sent automatically:

| Trigger | Email Sent To |
|---|---|
| Registration confirmed | Participant |
| Team request received | Participant |
| Schedule published | All registered participants |
| Event result declared | All participants in that event |
| Certificate ready | Winners |
| Payment received | Participant + Treasurer |

#### Feature 20 — Auto Certificate Generation
- Winners get certificates auto-generated with:
  - Their name (pulled from DB)
  - Event name, position (1st / 2nd / 3rd)
  - Fest name, date, organizer signature image
  - Unique certificate ID (verifiable)
- PDF generated and emailed automatically when result entered
- **Verification link** on certificate → opens browser → confirms authenticity

#### Feature 21 — Volunteer Task Management
- Assign volunteers to specific events/venues/time slots
- Volunteer sees their duty schedule on login
- Check-in/check-out logging for volunteers
- Volunteer performance report (hours served, tasks completed)

---

## 📱 Complete GUI Screens List

| # | Screen | User |
|---|---|---|
| 1 | Landing / Login Screen | All |
| 2 | Super Admin Dashboard | Super Admin |
| 3 | Fest Creation Wizard | Super Admin |
| 4 | College Registration Form | Coordinator |
| 5 | College Dashboard | Coordinator |
| 6 | Participant Registration Form | Participant |
| 7 | Participant Dashboard + Recommendations | Participant |
| 8 | Event Catalog with Filter | Participant |
| 9 | Event Detail + Registration | Participant |
| 10 | Team Formation Screen | Participant |
| 11 | My Schedule Screen | Participant |
| 12 | QR Entry Pass Screen | Participant |
| 13 | Face Recognition Entry Gate | Volunteer |
| 14 | Event Manager Dashboard | Event Manager |
| 15 | Result Entry Screen | Judge |
| 16 | Live Leaderboard Screen | Public Display |
| 17 | FestAura Pulse Analytics Dashboard | Super Admin |
| 18 | College Performance Chart | Super Admin |
| 19 | Event Heatmap Screen | Super Admin |
| 20 | Feedback Collection Screen | Participant |
| 21 | Feedback Analytics Screen | Super Admin |
| 22 | Certificate Preview & Download | Participant |
| 23 | Volunteer Duty Screen | Volunteer |
| 24 | Revenue & Sponsorship Dashboard | Super Admin |
| 25 | Settings & Configuration | Super Admin |

---

## 🗄️ Database Tables

```
colleges, coordinators, users, roles,
events, event_categories, event_registrations,
teams, team_members, team_requests,
schedules, venues, schedule_slots,
entry_logs, face_encodings,
results, scores, certificates,
feedback, feedback_responses,
sponsors, sponsorship_amounts,
volunteers, volunteer_duties,
notifications, email_logs,
payments, transactions,
ml_recommendations, ml_clusters, ml_predictions
```

**Total: 28 tables**

---

## 👨‍💻 Division of Work — 3 CS Students

| Member | Domain | Modules |
|---|---|---|
| **Student 1** | Backend + ML | DB design, all DAO/service classes, KNN recommendation engine, Decision Tree no-show predictor, K-Means clustering, Weka integration |
| **Student 2** | GUI + Image Processing | All 25 JavaFX screens, OpenCV face recognition module, photo validation, ID card generator, QR pass generation |
| **Student 3** | Analytics + Automation | Live analytics dashboard (JFreeChart), college leaderboard, heatmap, certificate PDF (iText7), email automation (JavaMail), feedback analytics |

---

## 🛠️ Tech Stack

| Component | Technology |
|---|---|
| Language | Java 17 |
| GUI | JavaFX 17 + FXML + CSS |
| Database | MySQL 8.0 |
| ML Library | Weka 3.9 (Java-native) |
| Image Processing | OpenCV 4.x (Java bindings) |
| Charts | JFreeChart 1.5 |
| QR Generation | ZXing 3.5 |
| PDF | iText7 |
| Email | JavaMail API |
| Webcam | Sarxos Webcam Capture API |
| Build Tool | Maven |

---

## 🎯 Your Innovation Statement for Viva

> *"FestAura is a multi-college intelligent fest management platform that goes beyond
> simple registration by introducing three novel layers: FestAura Vision uses OpenCV
> face recognition for contactless participant entry, FestAura Mind uses Weka-based
> ML algorithms to recommend events and predict no-shows, and FestAura Pulse provides
> a live data science analytics dashboard with real-time leaderboards, heatmaps, and
> post-fest insights — making it the only student-built fest system that combines
> Image Processing, Machine Learning, and Data Science in a single Java desktop
> application."*

---

## 📋 Project Summary Card

| Field | Details |
|---|---|
| **Project Name** | FestAura |
| **Full Title** | FestAura — Smart Campus Event Experience Platform |
| **Domain** | Image Processing + Machine Learning + Data Science |
| **Language** | Java 17 |
| **GUI** | JavaFX 17 |
| **Database** | MySQL 8.0 |
| **Total Screens** | 25 |
| **Total DB Tables** | 28 |
| **Team Size** | 3 CS/IT Students |
| **Timeline** | 2–4 Months |
| **Difficulty** | Advanced |
| **Target Users** | Multi-college inter-fest organizers & participants |
