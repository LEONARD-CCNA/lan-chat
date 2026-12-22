# lan-chat

Chat rooms and private messages for an office network, in plain Java. One person runs the server; everyone else runs the client, which finds the server on the network by itself. No accounts, no internet connection and no third-party libraries.

Built for KCA University's Network Programming and Distributed Systems units: TCP sockets, a line-based protocol, a thread per connection (virtual threads), UDP broadcast discovery, and the problems a real server meets, such as slow clients, floods, huge lines and dropped connections.

```text
$ java -jar lan-chat.jar client --nick brian
Looking for a chat server on this network...
Found office-chat at 192.168.1.20:4040
Connected to office-chat.
You're brian. Type /help to see what you can do.
* You joined #general
[#general 09:12] amani: morning all, the printer on floor 2 is fixed
In #general: amani, brian
anyone for lunch?
[#general] brian: anyone for lunch?
/msg amani 1pm at the usual place?
(private to amani) 1pm at the usual place?
(private from amani) yes, see you there
```

## Run it

You need Java 21 or newer.

```bash
mvn package                  # builds target/lan-chat.jar and runs the tests
```

On the computer that will be the server:

```bash
java -jar target/lan-chat.jar server --name office-chat
```

On everyone else's:

```bash
java -jar target/lan-chat.jar client --nick amani                    # finds the server by itself
java -jar target/lan-chat.jar client 192.168.1.20 --nick amani        # or name it
java -jar target/lan-chat.jar client 192.168.1.20:5000 --nick amani --room "#sales"
java -jar target/lan-chat.jar find                                    # list servers on this network
```

The server listens on TCP port 4040 and answers discovery on UDP port 4041. If the server computer has a firewall, allow both. Server options: `--port`, `--name`, `--max-clients` (200), `--discovery-port` and `--no-discovery`.

In the client, type a message and press Enter to say it in your current room.

| Command | What it does |
|---|---|
| `/join #room` | join a room, creating it if needed, and talk there |
| `/switch #room` | talk in another room you've joined |
| `/part [#room]` | leave a room |
| `/msg name text` | a private message |
| `/who [#room]` | who is in a room |
| `/rooms` | every room and how many people are in it |
| `/nick newname` | change your nickname |
| `/quit [message]` | leave |

## How it works

```text
                     UDP 4041: "LANCHAT DISCOVER 1"  (broadcast)
   client  ─────────────────────────────────────────────────►  server
           ◄─────────────────────────────────────────────────
                     "LANCHAT SERVER 1 4040 office-chat"

           TCP 4040: one UTF-8 line per command or event
           ─────────────────────────────────────────────────►
           NICK amani / JOIN #general / MSG #general hello
           ◄─────────────────────────────────────────────────
           HELLO, OK, JOIN, MSG, PM, HIST, NAMES, ERR ...
```

- **Discovery.** The client broadcasts a short question on every network it's connected to. Each server that hears it answers with its name and port. Broadcasts don't cross routers, so this finds servers on your own network, the way a printer search does.
- **Rooms outlive the people in them.** An empty room keeps its last 50 messages so people can catch up. When there are 100 rooms, opening another drops the empty one that has been quiet longest.
- **One lock, two threads per person.** All the server's state (who's connected, rooms, history) sits in one `Hub` behind one lock, because every change to it is tiny. Each connection has a reader thread and a writer thread. They're virtual threads, so hundreds of idle connections cost almost nothing.
- **Slow clients can't slow everyone else down.** Messages go into each person's own bounded outbox, never straight onto their socket, so broadcasting never waits on a slow network. A client whose outbox fills up, because it has stopped reading, is disconnected.
- **History.** Each room keeps its last 50 messages with their times, and people who join get them first. A room with history survives everyone leaving, so the morning shift can catch up.

## The protocol

One UTF-8 line per message, ending in `\n`. Commands are case-insensitive; nicknames and room names are compared without case.

| Client sends | Server replies |
|---|---|
| `NICK amani` | `OK NICK amani`, or `NICK old new` to roommates when you change it |
| `JOIN #general` | `JOIN #general amani` to everyone in the room, then `HIST #general <time> <nick> <text>` for recent messages and `NAMES #general amani brian` |
| `PART #general` | `PART #general amani` to everyone in the room |
| `MSG #general text` | `MSG #general amani text` to everyone in the room, you included |
| `PM brian text` | `PM amani brian text` to brian and back to you |
| `WHO #general` | `NAMES #general amani brian` |
| `ROOMS` | `ROOMS #general:2 #sales:1` |
| `PING [token]` | `PONG [token]` |
| `QUIT [text]` | `BYE`; your roommates get `QUIT amani text` |

On connecting the server says `HELLO <name> lan-chat/1`. Errors come as `ERR <CODE> <explanation>`, with codes `UNKNOWN_COMMAND`, `BAD_ARGUMENTS`, `BAD_NAME`, `NICK_REQUIRED`, `NICK_TAKEN`, `NOT_IN_ROOM`, `NO_SUCH_USER`, `LINE_TOO_LONG`, `SLOW_DOWN`, `SERVER_FULL` and `TIMEOUT`. Because it's plain text, `nc 192.168.1.20 4040` is a working, if basic, client.

## Protecting the server and the people on it

| Problem | What the server does |
|---|---|
| Someone sends a gigabyte with no newline | Lines are read with a hard limit of 1,024 bytes, so memory use stays fixed; the long line is refused and skipped |
| A stuck script floods a room | A token bucket per person allows a burst of 8, then 2 messages a second; extra lines get `ERR SLOW_DOWN` |
| A client stops reading | Its bounded outbox fills, and it's disconnected instead of holding up everyone else |
| A message hides terminal escape codes or a newline | Control and invisible format characters are removed before anyone sees the text, so nobody can repaint another person's screen, forge a second line or disguise a name with right-to-left tricks. Emoji still work |
| A laptop sleeps with the connection open | Nothing received for 5 minutes means the connection is dead; the client pings every minute to stay connected |
| Two people want the same name | Nicknames are unique without regard to case, so `Amani` and `amani` can't both be connected |
| The server is full | New connections get `ERR SERVER_FULL` and are closed |

There's no encryption or login: it's meant for a trusted office network, where anyone on it could see the traffic anyway. Put it behind TLS and accounts before using it anywhere else.

## Tests

```bash
mvn verify
```

61 tests, with JUnit 6. The server tests start a real server on a free port and talk to it through real sockets: rooms, history, making space when there are too many rooms, private messages, nickname changes, quitting and dropped connections, floods, over-long lines, idle timeouts, a full server, shutdown, and 20 clients sending at once. Discovery is tested over loopback, and the client's input and display handling on their own. The code compiles with every warning turned on and treated as an error.

GitHub Actions runs the tests on Java 21 and 25 on Linux and on Java 21 on Windows, then starts a real server and checks that one client sees another's message.

## Layout

```text
src/main/java/io/github/leonardccna/lanchat/
  protocol/    Command parser, name rules, text cleaning, the length-limited line reader
  server/      ChatServer (accepts connections), Session (one per client), Hub (rooms and people), RateLimiter
  discovery/   UDP broadcast question and the server's responder
  client/      terminal client: typed commands, how server lines are shown
  Main.java    server, client and find commands
```

## Licence

MIT
