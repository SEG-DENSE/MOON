# read benchmarks from ../../../benchmarks/benchmarks.py
import os
import sys
import os.path as osp

crt_dir = os.path.dirname(os.path.abspath(__file__))
benchmark_dir = os.path.join(crt_dir, "..", "..", "..", "benchmarks")
sys.path.append(benchmark_dir)

namespace = {}

with open(os.path.join(benchmark_dir, "benchmarks.py"), "r", encoding="utf-8") as f:
    exec(f.read(), namespace)

all_benchmarks = namespace["all_benchmarks"]

for k, v in all_benchmarks.items():
    app_path = v["app_path"]
    # add benchmark_dir to the front of each app_path
    app_path_list = app_path.split(":")
    app_path_list = [osp.join(benchmark_dir, p) for p in app_path_list]
    v["app_path"] = ":".join(app_path_list)
    
    # add benchmark_dir to the front of lib_path
    lib_path = v["lib_path"]
    v["lib_path"] = osp.join(benchmark_dir, lib_path)
    
    # add benchmark_dir to the front of tamiflex_log
    tamiflex_log = v["tamiflex_log"]
    if tamiflex_log != "":
        v["tamiflex_log"] = osp.join(benchmark_dir, tamiflex_log)


BENCHMARKS = list(sorted(all_benchmarks.keys(), key=lambda x: x.lower()))

MAINCLASSES = {k: v["main_class"] for k, v in all_benchmarks.items()}
APPPATH = {k: v["app_path"] for k, v in all_benchmarks.items()}
LIBPATH = {k: v["lib_path"] for k, v in all_benchmarks.items()}
TAMIFLEXLOG = {k: v["tamiflex_log"] for k, v in all_benchmarks.items()}
JREVERSION = {k: v["jre_version"] for k, v in all_benchmarks.items()}


# MAINCLASSES = {k: v["main_class"] for k, v in all_benchmarks.items()}
# APPPATH = {k: ":".join([osp.join(benchmark_dir, app_path) 
#                         for app_path in v["app_path"].split(":")]) 
#            for k, v in all_benchmarks.items()}

# LIBPATH = {k: osp.join(benchmark_dir, v["lib_path"]) for k, v in all_benchmarks.items()}
# TAMIFLEXLOG = {k: osp.join(benchmark_dir, v["tamiflex_log"]) if v["tamiflex_log"] != "" else "" for k, v in all_benchmarks.items()}
# JREVERSION = {k: v["jre_version"] for k, v in all_benchmarks.items()}
