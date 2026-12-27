# DocChat in 90 seconds

The words of the demo recording, for people who watch without sound.

| Time | On the screen | Spoken |
|---|---|---|
| 0:00 | The empty page | This is DocChat. You upload a document, ask questions about it, and see exactly where each answer came from. |
| 0:10 | Click **Try the sample handbook** | I start with the handbook of a made-up bike shop. DocChat splits it into passages and stores the meaning of each one. |
| 0:20 | Ask "How long until I get my money back?" | The handbook never says "money back". It says that the amount is "credited". The search compares meaning, so it still finds it. |
| 0:35 | Click the source link | Fourteen days, and here is the passage on page three. The page number comes from the database, so the model cannot make it up. |
| 0:45 | Upload `garden-scan.pdf`, then ask "Which shop pays refunds faster, Sunrise Bikes or Greenfield Garden Tools?" | The second file contains a scanned page. The model chooses its own steps, and the page shows each one. The answer cites both files. |
| 1:05 | Ask "What is the capital of France?" | The model knows this, but the documents do not say it. So it tells me that instead of answering from memory. |
| 1:13 | The accuracy tables on GitHub | I also measured it. On a long manual it first got 8 of 14 right. I found the cause, fixed it, and got 14 of 14. It is a small test, but it showed me what to repair. |
| 1:26 | The README | It is built with Spring Boot, Spring AI, Postgres and Angular. The code is on GitHub. |
