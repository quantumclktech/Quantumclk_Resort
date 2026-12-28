# Golden Hills Resort ERP: User Guide

**Draft, 28 December 2026.** This guide grows as each part of the ERP is finished. It covers the room board and housekeeping so far. Screenshots will be added from the test system before the guide is handed over.

| If you work in | Read |
|---|---|
| Reception, or as a manager | [Using the room board](#using-the-room-board) |
| Housekeeping, as a supervisor | [Inspecting rooms](#inspecting-rooms), and [Using the room board](#using-the-room-board) |
| Housekeeping, cleaning rooms | [Housekeeping on your phone](#housekeeping-on-your-phone) |

## Signing in

1. Open the ERP address your administrator gave you.
2. Press either card on the first page. Your account decides which screens open, not the card.
3. Enter your email address and password, then the code you are asked for.

You see only the screens your job needs. If something is missing, ask your administrator.

## Using the room board

Open **Rooms**. The **Board** shows every room as a tile, grouped by zone and floor.

### What the tiles say

| Tile | Meaning |
|---|---|
| **Ready** | Clean and checked. A guest can have this room |
| **Vacant clean** | Clean, waiting for the supervisor to check it |
| **Vacant dirty** | Empty, needs cleaning |
| **Occupied clean** | A guest is staying, the room is clean |
| **Occupied dirty** | A guest is staying, the room needs cleaning |
| **Out of service** | A short problem. Nobody can check in until it is solved |
| **Out of order** | Broken or under repair. Not for guests on these dates |

A tile can also say how long a room has been waiting, that it is being cleaned, until which day it is blocked, or when its next block starts.

### Find rooms quickly

- Press a number at the top, for example **Ready**, to see only those rooms. Press it again to see all rooms.
- Choose a room type, zone or floor to see only that part of the resort.

### Is the board up to date?

Look at the top right corner of the board:

- **Live**: changes appear by themselves within about a second. You don't need to reload the page.
- **Updating every 15 s**: the live connection is down. The board still updates, but a little later.
- **No connection**: you see the last known state. Check your internet before you give a room to a guest.

### Change a room

Press a tile to open the room. You see its state, its last changes and its blocks.

- The buttons under the room's details are the changes **you** may make now. Some ask for a reason, which is kept in the room's history.
- If you see "Room 101 was changed by … Check again.", someone else changed the room just before you. Look at the new state, then decide.

### Take a room out of use

This needs permission to block rooms, which managers have.

1. Press the tile, then **Block room**.
2. Choose **Out of order** if the room is broken, or **Out of service** for a short problem.
3. Choose the first and the last day. Both days are included.
4. Choose a reason, add a note if it helps, and press **Block room**.

After the last day the room comes back by itself and needs cleaning.

To see or change blocks, open the **Blocks** tab. **Calendar** shows 14 days at once; press a bar to change that block.

- **Extend**: keep the room blocked for longer.
- **Release**: the problem is solved, end the block now. The room then needs cleaning.
- **Cancel**: drop a block that has not started.

## Housekeeping on your phone

Sign in on your phone. **My rooms** opens. It lists the rooms that need cleaning, and rooms already being cleaned come first.

1. Go to the room. Press **Start** when you begin.
2. Clean the room.
3. Press **Finish** when it is done. The room leaves your list, and the supervisor sees it.

Good to know:

- **Occupied** means a guest is staying in the room. **Vacant** means it is empty.
- For now the list shows **every** room that needs cleaning, not only yours. Ask your supervisor which rooms to take.
- After you press a button, the buttons rest for a moment. This is normal.
- "**No connection, try again.**" means the ERP got no answer. Go where the signal is better and press again.
- "**Room 104 was changed by …**" means someone else changed that room first. Look at the list again.
- Pressed **Finish** too early? Tell your supervisor, who can send the room back to cleaning.

## Inspecting rooms

Open **Housekeeping**, then **Inspection**. It lists the clean rooms waiting to be checked. The room that has waited longest is first, and you see who cleaned it.

1. Go to the room and check it.
2. Press **Pass** if it is good. The room is **Ready**, and reception sees it at once.
3. Press **Fail** if it is not. Write what is wrong, for example "towels missing". The room goes back to the cleaning list, and the reason is kept in its history.

If the page says that inspection is switched off, clean rooms are Ready at once and there is nothing to check here.
