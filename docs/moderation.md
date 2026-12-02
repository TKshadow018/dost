# Report review (moderation) workflow

The privacy policy and `app/api/terms.html` promise that reports are reviewed, normally within 72 hours. Reports are stored in Firestore and are **not readable from the app** (rules deny client reads), so review happens in the Firebase console with project-owner access.

## Where reports are

| Collection | Created by | Key fields |
| --- | --- | --- |
| `peopleReports` | People (18+) report actions | `reporterUid`, `targetUid`, `conversationId` / `contactRequestId` / `profileUid`, `reason`, `priorityReview`, `createdAt` |
| `safetyReports` | Circle, groups, Cipher, Shield, Explore AI reports | `reporterUid`, `surface`, `targetId`, `groupId` / `conversationId` / `organizationId`, `reason`, `priorityReview`, `createdAt` |

`priorityReview == true` marks reports that involve teens or come from the Cipher/Shield safety paths. Review those first.
After a reporter deletes their account, `reporterUid` becomes `deleted-account`, and the report itself is kept.

## Daily review (at least every 72 hours)

1. Open Firebase console → `dost-app-ai` → Firestore → `safetyReports`, then `peopleReports`. Sort by `createdAt`, newest first. Filter `priorityReview == true` first.
2. For each report, open the referenced item:
   - `publicProfiles/{targetUid}` or `circleProfiles/{targetUid}` for profile content;
   - `peopleChats/{conversationId}` or `circleGroups/{groupId}` for metadata.
   Message text isn't attached automatically; the reporter may have pasted decrypted Cipher text into `reason`.
3. Decide and act:
   - **No action:** add a field `reviewedAt` (timestamp) and `outcome: "no_action"` to the report in the console.
   - **Remove content:** delete the offending profile document or group message in the console.
   - **Restrict the account:** Firebase console → Authentication → find the uid → **Disable account**. That blocks sign-in and token refresh.
   - **Remove the account:** use the same server deletion as the user flow (see `app/api/account_deletion_support.php`), or delete the Auth user and its documents by hand.
   - **Child safety (CSAM / grooming):** preserve the report, don't download the media, disable the account, and report to NCMEC (US) or the local authority.
4. Record `reviewedAt`, `reviewedBy`, and `outcome` on the report, so the 72-hour target can be audited.

## Not built yet

- There's no admin UI or API; console access is the review path.
- There are no automatic notifications for new reports. Consider a scheduled Cloud Function or a cron job that emails a daily count.
