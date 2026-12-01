<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="100" />
</p>

# repartFin

A personal Android app for preparing a monthly investment allocation.

It helps decide what to buy each month based on a monthly DCA amount, leftover cash from the previous month, tracked financial products, and their target allocation.

## Preview

<p align="center">
    <img src="docs/screen.png" width="300" />
</p>

## Features

The app has three tabs:

- **Ce mois** (this month): enter the amount to invest and get a short list of orders to place, as
  "N shares · limit X €". Each order shows its estimated cost. The total and the **Valider** (validate)
  button stay pinned at the bottom of the screen.
  - **Limit price** = latest price + a safety margin (2 % by default), rounded up to the cent. Orders
    still fill if the price rises before they execute. PEA orders are whole shares only.
  - Tap a line to copy the ISIN, the quantity or the limit price in a broker-friendly format, to see
    the allocation before and after the purchase, or to force a quantity.
  - **Valider** asks what was really bought: quantities and amounts paid, fees included. Leftover cash
    is computed from those real amounts and carried over to the next month.
  - A validated month is frozen. The last validated month can be corrected or reopened.
- **Portefeuille** (portfolio): the estimated value, plus current vs target allocation for each line.
  - Add or edit a line in a bottom sheet: name, `PEA`/`CTO`, ISIN (checksum validated), target
    allocation and shares held.
  - Archive a line, with an undo option.
  - Sync your holdings from a broker CSV, with a before/after preview.
- **Historique** (history): validated months with the amount invested, the purchases and the cash
  carried over.
- **Réglages** (settings): the default safety margin and the CSV export.
- Biometric lock, with the device PIN/pattern as a fallback.

## How To Use

1. In **Portefeuille**, add the lines you track. Their targets must add up to `100%`.
2. In **Ce mois**, enter the amount to invest this month.
3. Place the orders shown, using the limit price. Tap a line to copy the values you need.
4. Tap **Valider** and check the executed quantities and amounts.

## Upgrading From V1

V2 keeps the same package and local database. Installing it over V1 keeps your lines, shares held and
validated months; the Room migration 4 → 5 only adds columns. Months validated with V1 may hold unit
prices rounded up to the euro. Use **Corriger** (correct) on the last validated month to enter the real
amounts.

## Internet Access

The app needs an internet connection to fetch and refresh the latest available price for each tracked line.

The refresh button on the main screen updates the prices for the configured products. Use it before reviewing the monthly proposal if you want the calculation to use the most recent prices available.

## Data

Data is stored locally on the device. The app is not an online service and does not require a user account.

## Tech Stack

- Native Android
- Kotlin
- Jetpack Compose
- Room
- Gradle

## Disclaimer

This project is a personal tracking and allocation helper. It is not financial advice.
