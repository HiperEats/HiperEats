# Minutes: I3 checkpoint

**Date:** 4 December 2026
**Next checkpoint:** 11 December 2026

## 1. Purpose

Record what we closed in I3 and the decision about delivery distance. We reconstructed this record from Jira and GitHub. No formal meeting took place.

## 2. Closing I3

| Deliverable | Status |
|---|---|
| Authentication and accounts | Keycloak authentication and the web sign-in page were merged. The backend kept responsibility for platform roles and account status. The account management pages added the ability to list and create accounts. [Authentication PR #36](https://github.com/HiperEats/HiperEats/pull/36) · [Sign-in PR #42](https://github.com/HiperEats/HiperEats/pull/42) · [Accounts PR #44](https://github.com/HiperEats/HiperEats/pull/44) · [Create account PR #45](https://github.com/HiperEats/HiperEats/pull/45) |
| Operator views | Fleet state and scooter registration, activation, deactivation and retirement merged. [Fleet state PR #53](https://github.com/HiperEats/HiperEats/pull/53) · [Registration PR #47](https://github.com/HiperEats/HiperEats/pull/47) · [Activation and deactivation PR #48](https://github.com/HiperEats/HiperEats/pull/48) · [Retirement PR #49](https://github.com/HiperEats/HiperEats/pull/49) |
| Courier views | Available scooters and the courier shift merged. [Available scooters PR #51](https://github.com/HiperEats/HiperEats/pull/51) · [Shift PR #50](https://github.com/HiperEats/HiperEats/pull/50) |

**Professor's feedback at the 4 Dec checkpoint:** no feedback or response from the team is recorded in the available sources.

## 3. Decisions made

| # | Topic | Decision |
|---|---|---|
| 1 | Delivery distance in the MVP | On 1 December, the team agreed that starting a use (HE-32) and making a reservation (HE-33) would receive the delivery distance from the client until the platform could derive it from a simulated order. The team recorded this as an MVP limitation in HE-215. The business rules still apply to the supplied distance. [HE-215](https://hipereats.atlassian.net/browse/HE-215) |

## 4. Next steps

- Continuous delivery merged on 6 December and was included in the `iter3` release snapshot. [Continuous delivery PR #54](https://github.com/HiperEats/HiperEats/pull/54) · [Iteration 3 snapshot](https://github.com/HiperEats/HiperEats/tree/iter3)
