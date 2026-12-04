Decide whether this expense can be reimbursed under the company expense policy.

The expense, as extracted from the receipt (category <category>):

<receipt-json>

Assume it is submitted on the day of the receipt, by an employee based in the Madrid office, with no description: you know only what the receipt shows.

The policy rules that may apply:

<rules>

Answer with a JSON object with exactly these three keys, verdict first:
- verdict: APPROVED if the rules allow it as it is; REJECTED if a rule excludes it; NEEDS_REVIEW if the answer depends on something the receipt does not show (who attended a meal, whether it was a business trip, how many nights a stay lasted) or if no rule covers it.
- citedRuleIds: the ids of the rules your verdict is based on, only from the list above (for example R03). An empty list if none applies.
- reason: one or two sentences in English.
