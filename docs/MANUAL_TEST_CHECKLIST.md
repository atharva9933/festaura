# FestAura manual test checklist (Phases 1 to 4)

Everything here needs a screen, a webcam or a real mailbox, so it cannot be run by `mvn test`.
Tick each box when the **Expected** result happens. Write what you actually saw next to any item that fails.

Automated coverage already in place: 119 JUnit tests (services, matching maths, PDF, OpenCV models on face-free images,
FXML id/handler wiring) and live-database tests for the schema and the whole fest flow (`mvn -q test`).

## 0. Setup

- [ ] `database/schema.sql` has been applied to MySQL, including the two Phase 3 columns
  (`email_logs.error_message`, `entry_logs.reason`). Check in MySQL:
  `SHOW COLUMNS FROM entry_logs LIKE 'reason';` returns one row.
- [ ] `src/main/resources/db.properties` points at `festaura_db` with the `festaura_dev` user (git-ignored, never commit it).
- [ ] Start the app from the project folder: `mvn clean javafx:run` (never `java -jar`).
  **Expected:** the **FestAura** login window opens within a few seconds, no stack trace in the terminal.
- [ ] The seeded fest is **FestAura 2026**, dates **10 to 12 Sep 2026**. Every event date you pick below must fall inside those dates.

### Accounts you will use

Super Admin (seeded): `admin@festaura.com` / `Admin@123`

Create the rest in section 2 and 3, using these (any addresses work, except where a real inbox is needed for section 11):

| Role | Email | Password | College |
|---|---|---|---|
| Event Manager | `manager@fest.test` | `Password1` | none |
| Coordinator | `coord@fest.test` | `Password1` | College A |
| Volunteer | `volunteer@fest.test` | `Password1` | none |
| Judge | `judge@fest.test` | `Password1` | none |
| Sponsor | `sponsor@fest.test` | `Password1` | none |
| Participant 1 (you) | **your real email** | `Password1` | College A |
| Participant 2 | `p2@fest.test` | `Password1` | College A |

## 1. Login screen

- [ ] Click **Log In** with both fields empty. **Expected:** red text "Please enter both email and password."
- [ ] Email `admin@festaura.com`, password `wrong`. **Expected:** "Invalid email or password." and you stay on the login screen.
- [ ] Email `admin@festaura.com`, password `Admin@123`, press **Enter** in the password box. **Expected:** the Super Admin dashboard opens ("Welcome, System Admin").
- [ ] Click **Log out**. **Expected:** back at the login screen; the Back/Forward state is clean (no way to reach the dashboard without logging in again).

## 2. Super Admin: dashboard, college, accounts

Log in as `admin@festaura.com` / `Admin@123`.

- [ ] **Dashboard.** Four cards: Colleges Registered, Participants, Published Events, Registrations. **Expected:** all numbers match the database (a fresh database shows 0, 0, 0, 0). The college table is empty or lists your colleges.
- [ ] **+ Register College.** Leave the name empty, click **Save College**. **Expected:** "College name is required."
- [ ] Enter name `College A`, city `Pune`, max participants `abc`. **Expected:** "Max participants must be a whole number."
- [ ] Enter name `College A`, city `Pune`, affiliation `SPPU`, contact `99999`, max participants `2`. **Expected:** returns to the dashboard, College A is in the table, "Colleges Registered" went up by 1, Max/Event shows 2.
- [ ] **+ Create Account** for each staff row in the table above.
  - [ ] Leave Role empty. **Expected:** "Choose a role."
  - [ ] Role **Coordinator** with no college. **Expected:** "Choose a college."
  - [ ] Password `short`. **Expected:** "Password must be at least 8 characters."
  - [ ] Valid coordinator (College A). **Expected:** returns to dashboard, no error.
  - [ ] Create the same email again. **Expected:** "An account with this email already exists." (also with different letter case).
  - [ ] Create Event Manager, Volunteer, Judge, Sponsor accounts. **Expected:** each saves without error.
- [ ] **Manage Events** opens the event list (section 4). **Back / Log out** returns to the Super Admin dashboard (for the admin).

## 3. Participant sign-up (Screen 6)

From the login screen click **New participant? Register here**.

- [ ] Submit empty. **Expected:** "Full name is required."
- [ ] Bad email `abc`. **Expected:** "Enter a valid email address."
- [ ] Different passwords. **Expected:** "Passwords do not match."
- [ ] No college chosen. **Expected:** "Choose a college."
- [ ] The college drop-down lists College A.
- [ ] Register Participant 1 (your real email, College A) and Participant 2 (`p2@fest.test`). **Expected:** each returns you to the login screen; you can then log in with it.

## 4. Event Manager: create an event, status flow (Screens 14 and event form)

Log in as `manager@fest.test` / `Password1`. **Expected:** "Events - <name>" with an empty list.

- [ ] **+ New Event**, leave the name empty, **Save Event**. **Expected:** "Event name is required."
- [ ] Name `Quiz Night`, category Technical, max participants `0`. **Expected:** "Max participants must be greater than 0."
- [ ] Choose **Team** type with min `1` and max `4`. **Expected:** "A team needs at least 2 members."
- [ ] Fill the venue but leave the date empty. **Expected:** "Fill in venue, date, start and end time together (or leave all blank)."
- [ ] Date `15 Oct 2026` with venue and times. **Expected:** "Date must fall within the fest (2026-09-10 to 2026-09-12)."
- [ ] Start `12:00`, end `10:00`. **Expected:** "End time must be after start time."
- [ ] Save `Quiz Night`: Technical, max `5`, Solo, fee `0`, venue `Main Hall`, date **11 Sep 2026**, `10:00` to `12:00`.
  **Expected:** back on the list; the event shows status **Draft**, When `2026-09-11 10:00-12:00`, Venue `Main Hall`, Registered `0 / 5`.
- [ ] Also save a second event `Hackathon` (Technical, max `10`, **no** venue/date). **Expected:** When shows "Not scheduled".
- [ ] Select `Hackathon`, click **Move to: Published**. **Expected:** "Set a date, time and venue before publishing." and it stays Draft.
- [ ] Select `Quiz Night`, **Edit**, change the description, save. **Expected:** saved; the Edit button was enabled.
- [ ] Select `Quiz Night` and click **Move to: Published**, then **Move to: Registration Open**. **Expected:** after each click the Status column changes and the green line says "Quiz Night is now: ...". (If real email is set up, also see section 11.)
- [ ] Log out and log in as the **admin**, **Manage Events**. **Expected:** both events are listed (the admin sees all events). Log in as a **second** Event Manager if you created one: they must **not** see these events.

## 5. Participant: catalog, event detail, registration (Screens 7, 8, 9)

Log in as Participant 1. **Expected:** "Welcome, <name>", "Events Registered" = 0, empty "My Registrations".

- [ ] **Browse Events.** **Expected:** `Quiz Night` is listed with status "Registration Open". `Hackathon` (still Draft) is **not** listed.
- [ ] Type `quiz` in Search. **Expected:** only Quiz Night. Clear it. Set Category = Cultural. **Expected:** the list is empty. Set it back to All.
- [ ] Set Type = Team. **Expected:** empty. Back to All. Status = Registration Open. **Expected:** Quiz Night.
- [ ] Double-click the Quiz Night row (or select it and click **View / Register**). **Expected:** detail page with category, When, Venue, Type "Solo", fee "Free", "0 registered of 5 (5 left)".
- [ ] Click **Register**. **Expected:** green "You are registered for Quiz Night.", the button reads "Registered", seats show "1 registered of 5 (4 left)".
- [ ] Click **Cancel registration**. **Expected:** "Registration cancelled.", seats back to 5 left, **Register** enabled again. Register again.
- [ ] **Back to catalog**, then **Back**. **Expected:** "My Registrations" lists Quiz Night as "Registered" and the counter shows 1.
- [ ] Log in as Participant 2 and register for Quiz Night. Add a **third** participant from College A if you want to test the college limit: with College A's limit at `2`, the third should see "Your college has reached its participant limit for this event."
- [ ] As the Event Manager, select Quiz Night. **Expected:** the registrations table below lists both participants with college and email.

## 6. Coordinator dashboard (Screen 5)

Log in as `coord@fest.test` / `Password1`.

- [ ] **Expected:** college name "College A (Pune)", Participants = 2 (or more), Event Registrations matches, Max / Event = 2. The tables list your college's participants and their registrations.
- [ ] A coordinator created **without** a college would show "Your account isn't linked to a college..." (only possible by editing the database).

## 7. Judge, Volunteer and Sponsor landing screens

- [ ] `judge@fest.test`: subtitle "Events open for judging...". Lists events in Registration Closed / Ongoing / Results Declared (empty for now). **No** gate buttons.
- [ ] `volunteer@fest.test`: shows **Open Entry Gate** and **Open Face Gate** buttons.
- [ ] `sponsor@fest.test`: shows "Participants reached" and "Event registrations" cards and a Category / Events / Registrations table (Technical row with your registrations).

## 8. QR entry pass and QR gate (Screens 12 and the volunteer gate)

As Event Manager (or admin) move **Quiz Night** to **Registration Closed** (one more click on "Move to: Registration Closed").

- [ ] Log in as Participant 1, **My QR Pass**. **Expected:** a square QR code, your name, "Quiz Night - 2026-09-11" in the list.
- [ ] **Email me my pass** without email set up. **Expected:** red text "Email isn't set up yet (copy email.properties.example to email.properties)."
- [ ] Read the QR with your phone's camera/QR app. **Expected:** text that looks like `FA1|<userId>|<collegeId>|<24 hex characters>`. Copy it.
- [ ] Log in as the volunteer, **Open Entry Gate**. **Expected:** Quiz Night is in the Event list (only events in Registration Closed or Ongoing appear) and the scan box has focus.
- [ ] Paste the QR text and press Enter. **Expected:** green "Welcome, <name>! Entry granted for Quiz Night." and a GRANTED row in Recent scans.
- [ ] Paste the same text again. **Expected:** red "Already checked in for Quiz Night." (row DENIED).
- [ ] Edit one character of the text and scan. **Expected:** red "Invalid pass. Not a FestAura QR code, or it was tampered with."
- [ ] Type `hello` and scan. **Expected:** the same "Invalid pass" message.
- [ ] Scan the pass of a participant who is **not** registered for Quiz Night. **Expected:** red "Not registered for Quiz Night."
- [ ] Create a second event, leave it in **Registration Open**, then open the QR gate. **Expected:** that event is not in the gate's Event list (only Registration Closed or Ongoing events appear).

## 9. Photo upload and ID card (Features 7 and 8)

Log in as Participant 1, **My Photo & ID Card**. **Expected:** "No face photo on file yet..."

Have these test images ready: a sharp front-facing selfie, a blurry photo, a group photo, a landscape with no people, a side-profile photo, a tiny image (under 200 px), and a `.txt` file renamed to `.jpg`.

| Photo | Expected message after **Validate & save** |
|---|---|
| Landscape (no face) | "No face detected. Please upload a clear front-facing photo." |
| Group photo | "More than one face detected. Upload a photo with only you in it." |
| Blurry selfie | "The photo is too blurry. Please upload a sharper photo." |
| Side profile | "Please upload a clear front-facing photo. Face is turned to the side. Look straight at the camera." |
| Image under 200 px | "Image is too small. Use a photo at least 200 pixels on its shorter side." |
| Fake `.jpg` | "That file isn't a readable image (use JPG or PNG)." |
| Sharp front selfie | green "Photo accepted." and the status line changes to "Face photo saved. You can now use face-recognition entry." |

- [ ] Every row above behaves as written. Note any photo that is wrongly accepted or rejected (the threshold tuning depends on this).
- [ ] The preview image appears immediately after **Choose photo...** without freezing the window.
- [ ] A phone photo taken in portrait mode is **not rotated sideways** in the preview. If it is, tell me (EXIF rotation is not handled yet).
- [ ] **Generate & email ID card.** **Expected:** "ID card saved to ...idcard-<id>.pdf" (plus "Email was not sent (email not set up)." until section 11). Open the PDF: **one page**, FestAura header, your photo, name, college, `FA-0000nn` ID, your events (max 5, then "+ N more"), a QR code, "Show this QR at the gate".
- [ ] Files exist: `C:\Users\<you>\.festaura\photos\user-<id>.jpg` and `...\idcards\idcard-<id>.pdf`.
- [ ] Upload a second photo. **Expected:** it replaces the first (still one `user-<id>.jpg`).

## 10. Face gate with the live webcam (Screen 13)

Preconditions: Quiz Night is in **Registration Closed** or **Ongoing**; Participant 1 is registered and has a face photo (section 9); a second person (or a photo on a phone) who is **not** enrolled; a webcam plugged in and not used by another app.

Log in as the volunteer, **Open Face Gate**.

- [ ] The event list shows Quiz Night and the label says "N registered participant(s) have a face on file." (N counts people with both a registration and a photo).
- [ ] Click **Start camera**. **Expected:** within about 2 seconds a live preview appears, the button reads **Stop camera**, the message says "Waiting for a face...". The preview stays smooth (not frozen) for at least a minute.
- [ ] Look at the camera as Participant 1. **Expected within about 3 seconds:** green "Welcome, <name>! Entry granted for Quiz Night." and a GRANTED row with the time.
- [ ] Stay in front of the camera. **Expected:** no flood of repeated results (same face is ignored for 5 seconds), later a red "Already checked in for Quiz Night." row at most once per cooldown.
- [ ] Show a different, unenrolled face. **Expected:** red "UNMATCHED FACE - verify this person's ID manually." No GRANTED row is created.
- [ ] Hide your face / cover the lens. **Expected:** "Waiting for a face..."
- [ ] Try in dim light, with glasses on/off, and at about 1 m and 2 m. Write down where it fails. (This is what `MATCH_THRESHOLD` tuning is for.)
- [ ] Register Participant 2 (with a face photo) and check they are admitted too. A person registered for Quiz Night **without** a photo must not be admitted by face (use the QR gate for them).
- [ ] **Stop camera.** **Expected:** the preview clears and the camera light goes off.
- [ ] Start the camera again, then click **Back** without stopping it. **Expected:** the dashboard opens and the camera light goes off.
- [ ] Start the camera and close the whole window. **Expected:** the program exits and the camera light goes off.
- [ ] Unplug the webcam, click **Start camera**. **Expected:** red message "No webcam found. Plug one in and try again." and the app keeps working.
- [ ] In MySQL: `SELECT entry_method, result, reason FROM entry_logs ORDER BY entry_log_id DESC LIMIT 10;` **Expected:** face entries have `FACE`, QR entries `QR`, and DENIED rows carry a reason.

## 11. Real email sending (Feature 19)

Set up once:

1. Copy `src/main/resources/email.properties.example` to `src/main/resources/email.properties` (it is git-ignored).
2. For Gmail: `smtp.host=smtp.gmail.com`, `smtp.port=587`, `smtp.starttls=true`, `smtp.user=<your address>`, `smtp.password=<a Google App Password>`, `mail.from=FestAura <your address>`.
3. Restart the app.

- [ ] Register Participant 1 (your **real** email) for a new Registration Open event. **Expected:** an email "Registration confirmed: <event>" arrives within a minute.
- [ ] As Event Manager move that event to the next status. **Expected:** every registered participant with a reachable address receives "<event> is now: <status>", and the manager's screen adds "- N email(s) sent."
- [ ] Participant 1 > **My QR Pass** > **Email me my pass**. **Expected:** green "Pass emailed to <address>." and the email has `festaura-pass.png` attached; the image opens and scans.
- [ ] **Generate & email ID card.** **Expected:** green message ending "and emailed to you." and the email has `festaura-id-card.pdf` attached.
- [ ] Break the password in `email.properties`, restart, try **Email me my pass**. **Expected:** red "The email could not be sent. See email_logs for the reason." and the app does not crash or freeze.
- [ ] `SELECT recipient_email, subject, trigger_type, status, error_message FROM email_logs ORDER BY email_log_id DESC LIMIT 10;`
  **Expected:** SENT rows for the good sends, FAILED rows with an `error_message` for the bad one. With no `email.properties`, every attempt is FAILED with "SMTP not configured (see email.properties.example)".

## 12. Cleanup after manual testing

Only if you want the database back to the seeded state. Do **not** run this on data you want to keep.

```sql
USE festaura_db;
DELETE FROM events WHERE name IN ('Quiz Night', 'Hackathon');
DELETE FROM users WHERE email LIKE '%@fest.test';
DELETE FROM colleges WHERE college_name = 'College A';
```

(Your own real-email participant and its rows stay until you delete that user by hand.)

## Not built yet (do not test)

Fest Creation Wizard (3), Team Formation (10), My Schedule (11), Result Entry (15), Live Leaderboard (16), Pulse analytics (17 to 19),
Feedback (20, 21), Certificates (22), Volunteer duty (23), Revenue and Sponsorship (24), Settings (25), the "Recommended for You" panel, and
automatic emails for results, certificates, schedule and payments.
