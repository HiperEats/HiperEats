# Iteration 3 checkpoint record

**Reference date:** 4 December 2026
**Record type:** Retrospective summary from Jira and GitHub. No formal meeting took place.

## 1. Work completed

- Keycloak authentication and the web sign-in page were merged. The backend kept responsibility for platform roles and account status. The account management pages added the ability to list and create accounts. [Authentication PR #36](https://github.com/HiperEats/HiperEats/pull/36) · [Sign-in PR #42](https://github.com/HiperEats/HiperEats/pull/42) · [Accounts PR #44](https://github.com/HiperEats/HiperEats/pull/44) · [Create account PR #45](https://github.com/HiperEats/HiperEats/pull/45)
- The team added the operator's fleet-state view and the scooter registration, activation, deactivation and retirement pages. Couriers could see available scooters and check their shift. [Fleet state PR #53](https://github.com/HiperEats/HiperEats/pull/53) · [Registration PR #47](https://github.com/HiperEats/HiperEats/pull/47) · [Activation and deactivation PR #48](https://github.com/HiperEats/HiperEats/pull/48) · [Retirement PR #49](https://github.com/HiperEats/HiperEats/pull/49) · [Available scooters PR #51](https://github.com/HiperEats/HiperEats/pull/51) · [Shift PR #50](https://github.com/HiperEats/HiperEats/pull/50)

## 2. Team decision

On 1 December, the team agreed that starting a use (HE-32) and making a reservation (HE-33) would receive the delivery distance from the client until the platform could derive it from a simulated order. The team recorded this as an MVP limitation in HE-215. The business rules still apply to the supplied distance. [HE-215](https://hipereats.atlassian.net/browse/HE-215)

## 3. Feedback and follow-up

The sources reviewed contain no teacher feedback for 4 December or actions attributed to it. The next recorded delivery step was continuous delivery, which merged on 6 December and was included in the `iter3` release snapshot. [Continuous delivery PR #54](https://github.com/HiperEats/HiperEats/pull/54) · [Iteration 3 snapshot](https://github.com/HiperEats/HiperEats/tree/iter3)
