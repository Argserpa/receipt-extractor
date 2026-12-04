from eval_retrieval import QueryResult, hit_at, looks_spanish, mrr


def r(expected, returned, query="q"):
    return QueryResult(query, expected, returned)


def test_rank_is_the_first_expected_rule():
    assert r(["R03"], ["R04", "R03", "R05"]).rank == 2
    assert r(["R08", "R09"], ["R09", "R08"]).rank == 1
    assert r(["R03"], ["R04", "R05"]).rank is None


def test_hit_at_k_and_mrr():
    results = [r(["R03"], ["R03", "R04"]), r(["R03"], ["R04", "R05", "R03"]), r(["R03"], ["R04"])]
    assert hit_at(results, 1) == 1 / 3
    assert hit_at(results, 3) == 2 / 3
    assert mrr(results) == (1 + 1 / 3 + 0) / 3


def test_empty_results_give_zero():
    assert hit_at([], 3) == 0.0 and mrr([]) == 0.0


def test_language_guess():
    assert looks_spanish("comida con cliente")
    assert looks_spanish("peaje de autopista")
    assert not looks_spanish("can I expense a beer with lunch")
