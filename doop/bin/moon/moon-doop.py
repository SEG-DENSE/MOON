#!/usr/bin/env python3
import os
import shutil
import subprocess
import sys
from pathlib import Path

# Execute from Doop root directory.

DOOP = "./doop"
PRE_ANALYSIS = "context-insensitive"
APP = "temp"

MOON_CACHE = Path("moon/cache")
MOON_OUT = Path("moon/out")
DOOP_OUT = Path("out")

MAX_MATCH_LAYER = 1
IS_LIGHT = False

DEBUG = False

YELLOW = "\033[33m"
BOLD = "\033[1m"
RESET = "\033[0m"

def get_moon_str():
    return "Moon" if not IS_LIGHT else "MoonLight"

def run_cmd(args, title=None):
    if title:
        print(YELLOW + BOLD + "===========" + title + "===========" + RESET)
    print(" ".join(args))
    
    # get the return code, and raise an exception if it's not 0
    
    result = subprocess.run(args, check=True)
    if result.returncode != 0:
        raise RuntimeError(f"FAILED: {title}")


def remove_analysis_option(args):
    args = list(args)
    for opt in ["-a", "--analysis", "-id"]:
        if opt in args:
            i = args.index(opt)
            del args[i]  # remove -a / --analysis
            del args[i]  # remove its argument
    return args


def run_pre_analysis(preanalysis_id, init_args):
    args = remove_analysis_option(init_args)

    cmd = [DOOP] + args
    cmd += ["-a", PRE_ANALYSIS]
    cmd += ["--cache"]
    cmd += ["--id", preanalysis_id]
    cmd += ["--Xmoon-pre"]

    run_cmd(cmd, f"Running {get_moon_str()} pre-analysis ...")

    ci_db = DOOP_OUT / preanalysis_id / "database"
    app_cache_db = MOON_CACHE / APP
    app_cache_db.mkdir(parents=True, exist_ok=True)
    cache_db = app_cache_db / "database"

    # if cache_db.exists():
    #     shutil.rmtree(cache_db)
    # shutil.copytree(ci_db, cache_db)
    
    # use symlink
    if cache_db.exists() or cache_db.is_symlink():
        if cache_db.is_symlink():
            cache_db.unlink()
        else:
            shutil.rmtree(cache_db)

    os.symlink(ci_db.resolve(), cache_db)

import re
from pathlib import Path


def read_required_input_from_datalog(dl_file):
    """
    Read Soufflé .output declarations like:
      .output InstanceArrayLoadEdge(IO="file",filename="INSTANCE_ARRAY_LOAD_EDGE.csv",delimiter="\\t")
    and return
      ["INSTANCE_ARRAY_LOAD_EDGE"]
    """
    dl_file = Path(dl_file)

    required = []
    seen = set()

    pattern = re.compile(
        r'\.output\s+\w+\s*\([^)]*filename\s*=\s*"([^"]+\.csv)"',
        re.MULTILINE,
    )

    text = dl_file.read_text(encoding="utf-8")

    for match in pattern.finditer(text):
        filename = match.group(1)
        name = filename[:-4]  # Remove .csv suffix

        if name not in seen:
            required.append(name)
            seen.add(name)

    return required


def dump_required_doop_results(app, db_dir, dump_dir):
    """
    This follows Zipper's style: copy selected Doop database CSV files into
    Moon's cache directory.

    You should adjust REQUIRED_INPUT according to the exact relations read by
    your Moon Database / FactReader.
    """

    explicit_required_inputs = read_required_input_from_datalog(
        "souffle-logic/main/moon-pre-analysis.dl"
    )
    implicit_required_inputs = [
        "Stats_Simple_InsensVarPointsTo",
    ]

    dump_dir.mkdir(parents=True, exist_ok=True)

    print(f"Dumping Doop analysis results for {app} ...")
    print(f"Warning: the implicit required inputs may be incomplete.", file=sys.stderr)

    for query in explicit_required_inputs + implicit_required_inputs:
        file_name = query + ".csv"
        src = (Path(db_dir) / file_name).resolve()
        dst = Path(dump_dir) / f"{app}.{query}"

        if not src.exists():
            raise FileNotFoundError(f"Required Doop result not found: {src}")

        if dst.exists() or dst.is_symlink():
            dst.unlink()

        os.symlink(src, dst)
        # print(f"  {src} -> {dst}")


def run_moon(app, db_dir, cache_dir, out_dir, moon_file):
    out_dir.mkdir(parents=True, exist_ok=True)

    moon_args = [
        "-db",
        str(db_dir),
        "-cache",
        str(cache_dir),
        "-app",
        app,
        "-out",
        str(out_dir),
        "-a",
        PRE_ANALYSIS,
        "-maxMatchLayer",
        str(MAX_MATCH_LAYER),
    ]

    if IS_LIGHT:
        moon_args.append("-isLight")

    if DEBUG:
        moon_args.append("-debug")

    cmd = ["./gradlew", "moon", "-Pargs=" + " ".join(moon_args)]

    run_cmd(cmd, f"Running {get_moon_str()} ...")

    if not moon_file.exists():
        raise FileNotFoundError(
            f"{get_moon_str()} output file not found: {moon_file}\n"
            f"Please adjust `moon_file` in run_moon() to match your real output filename."
        )


def run_main_analysis(init_args, moon_file):
    args = list(init_args)

    cmd = [DOOP] + args

    # You need to implement/support this option in Doop's command-line driver.
    # For example, analogous to Zipper's --Xzipper.
    if not IS_LIGHT:
        cmd += ["--Xmoon", str(moon_file)]
    else:
        cmd += ["--Xmoonlight", str(moon_file)]
    cmd += ["--input-id", get_preanalysis_id(APP)]
    # cmd += ["--input-id", APP + "-facts"]
    cmd += ["--Xsymlink-input-facts"]

    run_cmd(cmd, f"Running main {get_moon_str()}-guided analysis ...")


def run_cached(init_args):
    cache_dir = MOON_CACHE / APP
    out_dir = MOON_OUT / APP
    db_dir = cache_dir / "database"

    moon_file = get_moon_file(out_dir)

    # run_moon(APP, db_dir, cache_dir, out_dir, moon_file)
    run_main_analysis(init_args, moon_file)


def get_preanalysis_id(APP):
    return APP + "-moon-ci"

def get_moon_file(out_dir):
    return out_dir

def run(init_args, onlyPre=False):
    Path("moon").mkdir(exist_ok=True)

    preanalysis_id = get_preanalysis_id(APP)

    run_pre_analysis(preanalysis_id, init_args)

    ci_db = DOOP_OUT / preanalysis_id / "database"
    moon_cache_dir = MOON_CACHE / APP

    dump_required_doop_results(APP, ci_db, moon_cache_dir)

    out_dir = MOON_OUT / APP
    moon_file = get_moon_file(out_dir)
    run_moon(
        APP,
        db_dir=moon_cache_dir / "database",
        cache_dir=moon_cache_dir,
        out_dir=out_dir,
        moon_file=moon_file,
    )

    if IS_LIGHT:
        args = list(init_args)
        for opt in ["-a", "--analysis"]:
            if opt in args:
                i = args.index(opt)
                if not args[i + 1].startswith("moonlight"):
                    args[i + 1] = "moonlight-" + args[i + 1]
                    break
        init_args = args

    if not onlyPre:
        run_main_analysis(init_args, moon_file)
    else:
        print("Only running pre-analysis and dumping cache, skipping main analysis.")

if __name__ == "__main__":
    if len(sys.argv) < 3:
        print("Usage:")
        print("  bin/moon/moon-doop.py DOOP_ARGS... APP")
        print("  bin/moon/moon-doop.py DOOP_ARGS... APP cache")
        print("  bin/moon/moon-doop.py DOOP_ARGS... APP isLight")
        print("  bin/moon/moon-doop.py DOOP_ARGS... APP isLight cache")
        print("  bin/moon/moon-doop.py DOOP_ARGS... APP isLight cache onlyPre")
        sys.exit(1)

    # first, check if the last arguments are "cache" or "isLight", and set APP and IS_LIGHT accordingly.
    is_cache = False
    is_isLight = False
    onlyPre = False
    all_args = sys.argv[1:]  # all arguments except the script name
    while all_args and all_args[-1] in ["cache", "isLight", "onlyPre"]:
        if all_args[-1] == "cache":
            is_cache = True
            all_args = all_args[:-1]  # remove the last argument
        elif all_args[-1] == "isLight":
            is_isLight = True
            all_args = all_args[:-1]  # remove the last argument
        elif all_args[-1] == "onlyPre":
            onlyPre = True
            all_args = all_args[:-1]  # remove the last argument

    IS_LIGHT = is_isLight
    APP = all_args[-1]
    all_args = all_args[:-1]  # all arguments except the last one, which is APP
    print(all_args)

    for opt in ["-a", "--analysis"]:
        if opt in all_args:
            i = all_args.index(opt)
            analysis_name = all_args[i + 1]
            if analysis_name not in ["2-object-sensitive+heap", "3-object-sensitive+2-heap"]:
                raise ValueError(f"Unsupported analysis for Moon: {analysis_name}\n"
                                 f"Please use one of: 2-object-sensitive+heap, 3-object-sensitive+2-heap")
            MAX_MATCH_LAYER = int(analysis_name[0]) - 1  # extract the number from "2-object-sensitive+heap"
            break

    # os.environ["DOOP_PLATFORMS_LIB"] = "/home/lollipop/Desktop/doop-benchmarks"

    if is_cache:
        run_cached(all_args)
    else:
        run(all_args, onlyPre)

    # if sys.argv[-1] == "cache":
    #     APP = sys.argv[-2]
    #     run_cached(sys.argv[1:-2])
    # else:
    #     APP = sys.argv[-1]
    #     run(sys.argv[1:-1])
