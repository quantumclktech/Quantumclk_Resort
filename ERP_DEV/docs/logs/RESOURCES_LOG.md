# Resources Log (append-only)

Resource folder used: `/run/media/ash_63/DATA/Intership wrok/ERP_Resouce`. The rule path `/run/media/ash_63/DATA/ERP_Resouce` doesn't exist; see Q-001. Read-only; text extracted into the session scratchpad only, nothing written into the folder.

| Date | Resource | sha256 (first 16) | Used for |
|---|---|---|---|
| 2026-11-15 | QuantumCLK_Resort_ERP_Architecture_and_Phase_1_Blueprint.md (+ identical "(1)" copy) | 314f7c8e93a25b64 | Phase 1 baseline: architecture, scope, identity, RBAC; new extract `phase1-blueprint-extract.md` |
| 2026-11-15 | QuantumCLK_Resort_ERP_SOW.docx | 2adc277bcc874f5e | §3–§12, §22 roles, §24 integrations, §25 security, §26 phases, change-request clause. Extract restored from archive (hash unchanged) |
| 2026-11-15 | Golden_Hills_Discovery_Call_Summary_2026-10-28.md | 733068bcd2dc90d0 | Booking/payment/ID-proof context; sales/QR terms searched (none for sales roles or a QR stand) |
| 2026-11-15 | WhatsApp Audio 2026-10-28 … transcript.txt | 34c653a0e3faa092 | Searched for inquiry/advance/QR terms; extract restored (hash unchanged) |
| 2026-11-15 | Golden_Hills_Combined_Client_Questionnaire.docx | 387146cdd2df8dae | Read: blank form (no client answers yet) |
| 2026-11-15 | Resort_ERP_Engineering_Playbook.md | b07c08410cb4063b | §2.3 AI-tool rule (Q-002); extract restored (hash unchanged) |
| 2026-11-15 | resort_erp_tech_stack_proposal.pdf | 2d55dffd03fe4773 | Stack confirmation; extract restored (hash unchanged) |
| 2026-11-15 | Golden_Hills_Resort_Landing_Page_Client_Requirements_Updated.docx | 3e8a6ac90fa9ff4b | Extract restored (hash unchanged) |
| 2026-11-15 | Resort_ERP_Software_Requirements_Specification.pdf | a5600e41e84b3165 | §1 scope, §3.2 event enquiry form, §5.1 reservation authority, §10 client designations, §11.1 RBAC matrix (delete = Owner/MD only), §11.2 channels (WhatsApp + email, **no SMS**). Used for Q-007/Q-008/Q-019/Q-027/Q-029 |

Not consulted: pricing/experience PDFs, loyalty voucher and membership spreadsheets, manning/timesheet files (not relevant to Phase 1 identity and leads).

2026-11-15: Ashish confirmed `/run/media/ash_63/DATA/Intership wrok/ERP_Resouce` as the official resource folder (Q-001). The erp-prp rules now name this path.

| Date | Resource | sha256 (first 16) | Used for |
|---|---|---|---|
| 2026-11-16 | LM Mem ID.xlsx | 7ddbd976a756bcc0 | Membership ID series `GRH-LM-0101 … GRH-LM-0601` (D-117) |
| 2026-11-16 | Golden_Hills_Resort_Loyalty_Voucher_Numbers_5000.xlsx | fef2324a3d9c4363 | Member No. 1–5000 → `GRH-LM-0101 … GRH-LM-5100` (D-117) |
| 2026-11-16 | Golden Hills Resorts(experience and pricing).pdf | 07c0157af2e9b9d0 | Searched for a membership fee / benefits: none found (Q-030, Q-032) |
| 2026-11-16 | Golden_Hills_Discovery_Call_Summary_2026-10-28.md | 733068bcd2dc90d0 | "Guest details: … ID proof (Aadhaar or driving licence)" → Gold Member ID proof Aadhaar or DL (D-131) |
| 2026-11-28 | GHR_Vouchers_Final.pdf | 0cb56f6fbad8a878 | Gold booklet vouchers: 55 leaves, 14 kinds, printed validity Jan–Dec 2027 → `source-extracts/loyalty-booklet-extract.md`, 2.7 plan (D-170…D-172) |
| 2026-11-28 | GHR_Coupons_Final (1).pdf | 6c655ed834cb06e2 | Gold booklet coupons: 125 leaves, 13 kinds, no printed validity → same extract and plan |
| 2026-11-28 | Golden Hills Resorts(experience and pricing).pdf | 07c0157af2e9b9d0 | Re-read for 2.8: venue names (Vedika Hall, Camelot Hall, Butterfly Lawn, Open Lawn, Pool Deck, Pool Side Gazebo, Bistro); no spa menu/prices; Mystery Experience catalogue by Wow Hospitality (out of SOW, Q-115) |
| 2026-11-28 | GHR Resorts Mystery Experiences.pdf | 6ee8e6f8fd789d7e | Wow Hospitality "Mystery Experiences" business model (B2C/B2B, experience wallet): not in SOW → Q-115 |
| 2026-11-30 | Golden_Hills_Restaurant_ERP_Implementation_Proposal.docx | e78df3397ec0eba5 | Read in full for a review of the ERP-11 restaurant proposal (v1.0, 28 Nov 2026, written by a teammate); compared with ADR-001, D-158/D-159, D-166, D-184, D-212. No decisions taken yet |
| 2026-11-30 | Resort_ERP_Software_Requirements_Specification.pdf | a5600e41e84b3165 | Re-read for Phase 3: §1, §2.1 meal plans, §3.1 six F&B cost centres, §3.2 banquet per-plate, §9 Module 5 dining POS + room QR portal, §10 F&B roles, §11.1 delete only Owner/MD, §11.2 zero SMS → `03-phases/phase-3/PHASE-3-RESTAURANT-PLAN.md` (some table text garbled in extraction; facts marked to confirm, Q-178) |
| 2026-12-15 | QuantumCLK_Resort_ERP_SOW.docx | 2adc277bcc874f5e | §22 roles and permission controls for ADR-007 (2.2-R1); hash matches `source-extracts/sow-extract.md` |
| 2026-12-15 | Resort_ERP_Software_Requirements_Specification.pdf | a5600e41e84b3165 | §2 tariff authority, §5.1 reservation/override authority, §6 refund authority, §10 designations, §11.1 RBAC matrix (delete only Owner/MD) → ADR-007, D-418, Q-214…Q-216 |
| 2026-12-15 | Golden_Hills_Combined_Client_Questionnaire.pdf | b2ed39010903f822 | §11 roles table re-checked: still a blank form (no client answers) |
