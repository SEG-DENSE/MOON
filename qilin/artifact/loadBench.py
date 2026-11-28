# read benchmarks from ../../benchmarks/benchmarks.py
import os
import sys
import os.path as osp

crt_dir = os.path.dirname(os.path.abspath(__file__))
# crt_dir's ../../benchmarks/benchmarks.py is the benchmarks.py we want to read
benchmark_dir = os.path.join(crt_dir, "..", "..", "benchmarks")
sys.path.append(benchmark_dir)

namespace = {}

with open(os.path.join(benchmark_dir, "benchmarks.py"), "r", encoding="utf-8") as f:
    exec(f.read(), namespace)

all_benchmarks = namespace["all_benchmarks"]


BENCHMARKS = list(sorted(all_benchmarks.keys(), key=lambda x: x.lower()))
MAINCLASSES = {k: v["main_class"] for k, v in all_benchmarks.items()}
APPPATH = {k: ":".join([osp.join(benchmark_dir, app_path) 
                        for app_path in v["app_path"].split(":")]) 
           for k, v in all_benchmarks.items()}

LIBPATH = {k: osp.join(benchmark_dir, v["lib_path"]) for k, v in all_benchmarks.items()}
TAMIFLEXLOG = {k: osp.join(benchmark_dir, v["tamiflex_log"]) if v["tamiflex_log"] != "" else "" for k, v in all_benchmarks.items()}
JREVERSION = {k: v["jre_version"] for k, v in all_benchmarks.items()}
