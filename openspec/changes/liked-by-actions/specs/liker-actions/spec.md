## ADDED Requirements

### Requirement: Liker actions on an entry

Where Ekşi names the likers of an entry to the signed-in user, both clients SHALL offer
"beğenenleri engelle" (or "beğenenleri sessize al" under `enableMute`) and "beğenenleri
takip et" in the menu of another author's entry whose `data-likecount` is above zero.

#### Scenario: Another author's liked entry
- **WHEN** the menu of another author's entry with likes opens
- **THEN** both items are present

### Requirement: Liker collection

A run SHALL read `/entry/begenenler?entryId=<id>` and act on each distinct account named
there, as the favouriter run does. Rows that are not accounts SHALL be ignored.

#### Scenario: Anonymous likes
- **WHEN** the list holds only "+3 eski şükela"
- **THEN** no account is acted on and the run reports that no account was found
