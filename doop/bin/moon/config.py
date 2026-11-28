default_result_dir = "doop_result"

plain = "Plain"
moon = "Moon"
moonlight = "MoonLight"
zipper = "Zipper"
zippere = "ZipperE"
o2 = "2o"
o3 = "3o"
ci = "ci"
oot = "OOT"
oom = "OOM"
csc = "CSC"
oot_time = (
    1.5 * 3600
)  # 1.5 hours, which is the timeout threshold we used in the experiment


selective_time_str = "analysis execution time (sec)"
mfc_str = "#fail-cast"
reachable_str = "#reach-mtd"
calledge_str = "#call-edge"
polycall_str = "#poly-call"
speedup = "Speedup"

heriustic_time_str = "heuristics Time:"

                  
def benchmarks():
    from loadBench import all_benchmarks as all_b
    all_benchmarks = all_b.copy()
    # The underlying fact generation engine of Doop is not able to handle these projects, so we omit them from the benchmark list.
    omit_projects = ["fop", "cassandra", 'kafka',"tradebeans", "tradesoap", "h2o", 'grasscutter'] 
    for p in omit_projects:
        if p in all_benchmarks:
            del all_benchmarks[p]
    return all_benchmarks



all_algos = [moonlight,moon, zippere,  zipper,  csc, plain]
all_sens = [ci, o2, o3]
all_precision_metrics = [mfc_str, reachable_str, calledge_str, polycall_str]
all_concerned_metrics = [
    selective_time_str
] + all_precision_metrics
two_phase_algos = [moon, moonlight, zipper, zippere]
doop_sens_map = {
    ci: "context-insensitive",
    o2: "2-object-sensitive+heap",
    o3: "3-object-sensitive+2-heap",
}


def get_doop_sens(sens):
    return doop_sens_map[sens]



