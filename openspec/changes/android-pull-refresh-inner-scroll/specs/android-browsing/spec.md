## ADDED Requirements

### Requirement: Pull-to-refresh yields to scrollable content under the finger

On the Android browser screen, a downward drag starting over content that can
still scroll up SHALL scroll that content and SHALL NOT trigger page refresh.
This binds the Android client only; the extension has no pull-to-refresh
gesture.

The decision SHALL use one generic page-side mechanism for every scrollable
element — message bodies, popups, menus, reply text areas — and SHALL NOT key
on a URL, class name, or message-screen selector. The probe SHALL inspect the
element under the touch point, its ancestors (including shadow hosts), and the
document scroller. Any of those with overflowing content and that can still
move toward its visual top (`scrollTop > 0`; for a `flex-direction:
column-reverse` scroller, `scrollTop > -(scrollHeight - clientHeight)` because
0 is the bottom and values are negative when scrolled up), with
touch-scrollable vertical overflow (`auto`, `scroll`, or `overlay`, or the root
scroller), SHALL count as scrollable up. At its visual top it SHALL NOT count.
Nested scrollers SHALL all be checked; the gesture belongs to the page if any
can scroll up. An `overflow: hidden` element scrolled only by script SHALL NOT
count as touch-scrollable. A cross-origin iframe is opaque to the parent
document and SHALL fall back to the parent's state. Public message-thread CSS
(`.msg-v2.msg-thread-page` fixed flex column with hidden overflow;
`.msg-thread-body`/`#msg-thread-body` `overflow-y:auto` flex child; shell
`html`/`body` hidden) SHALL be covered by this generic rule.

The native container SHALL ask the page once when a touch starts and SHALL NOT
claim a move while the answer is pending or when the page refuses. A drag that
starts on inner content, reaches its top, and continues with the same finger
SHALL NOT become a refresh; lifting and starting a new drag at the top with
nothing scrollable up SHALL refresh as before. A new touch SHALL start with no
state carried from the previous gesture. A second finger SHALL keep the gesture
from refreshing, and horizontal drags SHALL stay refused. Taps, long-presses
and pinches SHALL be unaffected.

The probe SHALL NOT add listeners, timers, polling, DOM observers, or network
requests; it runs only at touch start and returns a bare boolean. No page data
SHALL cross the bridge. If the page guard is absent or answers null (page code
did not run, navigation mid-drag, error page), the container SHALL FAIL OPEN to
the existing pull-to-refresh behaviour rather than leaving refresh disabled. If
the page does not answer within a short native deadline (about 500 ms, current
touch only), the touch SHALL count as allow; a late answer from that touch SHALL
be ignored. A late answer from an earlier touch SHALL be ignored.

#### Scenario: Long message scrolls up instead of refreshing

- **WHEN** the user drags down on a long message body that is scrolled away from its top, while the document itself is at the top
- **THEN** the message body scrolls up and the page does not reload

#### Scenario: Reaching the top mid-drag does not refresh

- **WHEN** the user starts that drag on the scrolled message, drags until the message is at its top, and keeps dragging with the same finger
- **THEN** no refresh is armed; the next downward drag from the top refreshes only after the finger lifts and a new touch begins

#### Scenario: New drag at the top refreshes

- **WHEN** the page is at the top and nothing under the touch point can scroll up, and the user starts a new downward drag
- **THEN** pull-to-refresh arms and reloads the page on release as before

#### Scenario: Generic detection covers menus and reply boxes

- **WHEN** a popup, menu, or reply text area under the finger can scroll up
- **THEN** the drag scrolls it and does not refresh, without any selector for that element

#### Scenario: Page scrolled down scrolls instead of refreshing

- **WHEN** the page document is scrolled away from the top and the user drags down
- **THEN** the page scrolls up and no refresh is armed

#### Scenario: Edge cases have defined fallbacks

- **WHEN** an outer scrollable ancestor is scrolled while an inner scroller is at its top, the drag is refused
- **WHEN** an `overflow: hidden` box was scrolled by script, it is not counted as touch-scrollable, so the existing refresh decision applies
- **WHEN** a touch starts over a cross-origin iframe, the parent state decides; the iframe's internal scroll is a documented limitation
- **WHEN** the page guard is missing or answers null, the existing pull-to-refresh decision applies

#### Scenario: Scrolled column-reverse chat scroller blocks refresh

- **WHEN** a flex-direction: column-reverse element under the finger has scrollTop -200 with a scrollable range of -600..0
- **THEN** it can still move toward its visual top, so the drag scrolls it and refresh is not armed; at scrollTop -600 (its visual top) refresh is allowed again

#### Scenario: Unanswered page times out to allow the touch

- **WHEN** the page never answers the guard query within 500 ms for the current touch
- **THEN** the touch counts as allow, pull-to-refresh works, and a page answer arriving later is ignored

#### Scenario: A late answer cannot poison the next touch

- **WHEN** a page answer from an earlier touch arrives after a new touch has started or after the finger lifted
- **THEN** the new touch keeps its own decision and the stale answer is ignored

#### Scenario: Other gestures and screens are unaffected

- **WHEN** the gesture is horizontal, uses two fingers, or is a tap or long-press
- **THEN** refresh is not triggered and the page gesture behaves as before
- **WHEN** the same container is used on Listeler or İşlem durumu with no page guard
- **THEN** pull-to-refresh behaves exactly as before
