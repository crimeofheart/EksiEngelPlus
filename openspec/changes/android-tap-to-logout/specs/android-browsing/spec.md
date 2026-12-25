## ADDED Requirements

### Requirement: Signing out from the session bar

While a session is signed in, tapping the session bar SHALL ask for confirmation, naming
the account, and SHALL load `/terk` only when the user confirms. The bar SHALL NOT respond
to a tap while the state is unknown. After signing out the bar SHALL
show the signed-out state without an app restart.

#### Scenario: Confirmed
- **WHEN** a signed-in user taps the bar and confirms
- **THEN** the session ends and the bar reads "giriş yapılmadı"

#### Scenario: Declined
- **WHEN** a signed-in user taps the bar and declines
- **THEN** nothing is loaded and the session stays

### Requirement: Signing in from the session bar

While signed out, tapping the session bar SHALL follow the page's own "giriş" link
(`#top-login-link`), or load `/giris` when the page has none.

#### Scenario: Signed out
- **WHEN** the signed-out bar is tapped
- **THEN** the same login page opens as from the site's "giriş" link
