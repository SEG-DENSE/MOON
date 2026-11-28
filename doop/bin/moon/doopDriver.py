#!/usr/bin/env python3
import os
import argparse
import subprocess
from config import benchmarks
BENCHMARKS = benchmarks()
all_projs = benchmarks().keys()
from config import (
    ci,
    csc,
    plain,
    moon,
    moonlight,
    get_doop_sens,
    zipper,
    zippere,
    csc
)


import re
import subprocess


def check_java_8() -> None:
    try:
        result = subprocess.run(
            ["java", "-version"],
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            check=False,
        )
    except FileNotFoundError:
        raise RuntimeError("Java is not installed or `java` is not in PATH.")

    output = result.stdout + result.stderr

    match = re.search(r'version "([^"]+)"', output)
    if not match:
        raise RuntimeError(f"Cannot parse Java version from output:\n{output}")

    version = match.group(1)

    if not version.startswith("1.8."):
        raise RuntimeError(
            f"Java 1.8 is required, but found Java {version}."
        )

    print(f"Java version OK: {version}")











env = os.environ.copy()
java8_home = "/usr/lib/jvm/java-8-openjdk-amd64"
env["JAVA_HOME"] = java8_home
env["PATH"] = os.path.join(java8_home, "jre/bin") + os.pathsep + env["PATH"]
def run_doop(command, saved_filepath, append):
    print(f"Running command: {command}")
    


    process = subprocess.Popen(
        command,
        shell=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        bufsize=1,
        env=env,
    )
    concered_lines = []
    all_lines = []
    for line in process.stdout:
        print(line, end="")  # show everything in terminal

        all_lines.append(line)

        if line.startswith("DOOP_RESULT:"):
            real_result = line[len("DOOP_RESULT:") :].strip()
            concered_lines.append(real_result)

    process.wait()

    # save extracted DOOP_RESULT lines
    with open(saved_filepath, "w" if not append else "a+") as output_file:
        for line in concered_lines:
            output_file.write(line + "\n")

    # also save full stdout to a separate file (saved_filepath + ".full")
    full_output_path = saved_filepath + ".full"
    with open(full_output_path, "w" if not append else "a+") as full_file:
        for line in all_lines:
            full_file.write(line)

    return process.returncode





def get_app_cmd(app):
    app_path = BENCHMARKS[app]["app_path"]
    if ":" in app_path:
        return ["-i"] + app_path.split(":")
    return ["-i", app_path]


def get_lib_cmd(app):
    lib_path = BENCHMARKS[app]["lib_path"]
    if ":" in lib_path:
        return ["-l"] + lib_path.split(":")
    if lib_path == "":
        return []
    return ["-l", lib_path]


def get_tamiflex_cmd(app):
    ref_log = BENCHMARKS[app]["tamiflex_log"]
    if ref_log == "":
        return ["--reflection-classic"]
    return ["--tamiflex", BENCHMARKS[app]["tamiflex_log"]]


def get_main_class_cmd(app):
    main_class = BENCHMARKS[app]["main_class"]
    if ":" in main_class:
        return ["--main"] + main_class.split(":")
    return ["--main", BENCHMARKS[app]["main_class"]]


def get_analysis_cmd(algo, sens):
    if algo == csc:
        return ["-a", "cut-shortcut"]
    return ["-a", f"{get_doop_sens(sens)}"]


def construct_arg(sens, app, algo, onlyPre=False):
    cmd = []
    if algo in [plain, csc]:
        cmd += ["./doop"]
    elif algo in [moon, moonlight]:
        cmd += ["bin/moon/moon-doop.py"]
    elif algo in [zipper, zippere]:
        cmd += ["bin/zipper.py"]
    else:
        raise ValueError(f"Unknown algo: {algo}")
    # construct args for benchmark:
    # main class, app_path, lib_path, tamiflex_log, jdk version,

    cmd += get_app_cmd(app)
    cmd += get_lib_cmd(app)
    cmd += get_tamiflex_cmd(app)
    cmd += get_main_class_cmd(app)
    cmd += get_analysis_cmd(algo, sens)

    cmd += ["--platform", "java_6"]  # use jdk 6
    cmd += ["--cs-library", "--no-merge-library-objects", "--Xno-ssa"]

    cmd += ["-id", f"{app}_{sens}_{algo}"]  # this is the run id, for doop command line.

    
    if algo not in [moon, moonlight, zipper, zippere]:
        cmd += ["--cache"]

    if algo in [moon, moonlight]:
        cmd += [f"{app}"]  # this is the app name, for moon python script only.
        if algo == moonlight:
            cmd += ["isLight"]
        if args.cache:
            cmd += ["cache"]
    elif algo in [zipper, zippere]:
        cmd += [f"{app}"]  # this is the app name, for zipper python script only.
        if algo == zippere:
            cmd += ["isExpress"]


    if onlyPre and algo in [moon, moonlight, zipper, zippere]:
        cmd += ["onlyPre"]


    return " ".join(cmd)  # clean up the output dir after each run to save disk space


def get_sens_and_algo(sens_list, algo_list):
    sens_algo_pairs = []

    if ci in sens_list and plain in algo_list:
        sens_algo_pairs.append((ci, plain))

    if ci in sens_list and csc in algo_list:
        sens_algo_pairs.append((ci, csc))

    # exclude ci from sens_list
    other_sens = [s for s in sens_list if s not in [ci]]
    other_algos = [a for a in algo_list if a not in [csc]]
    for sens in other_sens:
        for algo in other_algos:
            sens_algo_pairs.append((sens, algo))

    print(f"Run with sens and algo pairs: {sens_algo_pairs}")
    return sens_algo_pairs


def run(args):
    dir_name = args.dir
    sens_list = args.sens
    algo_list = args.algos
    projs = sorted(args.projs, key=str.lower)
    os.makedirs(dir_name, exist_ok=True)


    sens_and_algo = get_sens_and_algo(sens_list, algo_list)
    total_runs = len(projs) * len(sens_and_algo)
    total_counter = 0

    for app_idx, app in enumerate(projs):
        if len(projs) > 0 and app not in projs:
            continue

        for sen_algo_idx, (sens, algo) in enumerate(sens_and_algo):
            total_counter += 1

            if algo == plain and sens == csc:
                run_id = f"{app}_{csc}_{ci}"
            else:
                run_id = f"{app}_{algo}_{sens}"

            progress_id = f"A:{app_idx+1}/{len(projs)}|S:{sen_algo_idx+1}/{len(sens_and_algo)}|T:{total_counter}/{total_runs}"
            progress_id += "\t" + run_id

            saved_filepath = f"./{dir_name}/{run_id}.txt"
            if os.path.exists(saved_filepath) and not args.append:
                print(f"Skip for EXISTING: {progress_id}")
                continue
            import time

            print(
                f"NowTime: {time.strftime('%m-%d %H:%M')} Running:  {progress_id}"
            )

            command = construct_arg(sens, app, algo)
            print(f"Doop Command:")
            print(command)
            result = run_doop(command, saved_filepath, args.append)

            if not args.keep:
                rmCmd = f"rm -rf ./out/{app}_{sens}_{algo}"  # clean up the output dir after each run to save disk space
                print(f"Cleaning up output directory with command: {rmCmd}")
                os.system(rmCmd)
            


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Run Qilin experiments.")
    parser.add_argument("--full", action="store_true", default=False, help="Run the full analysis instead of just pre-analysis.")
    
    parser.add_argument("--keep", action="store_true", default=False, help="Keep intermediate files instead of deleting them.")
    parser.add_argument("--cache", action="store_true", help="Enable cache for Moon and MoonLight")

        

    parser.add_argument(
        "--projs",
        type=str,
        nargs="+",
        default=all_projs,
        choices=all_projs,
        help="List of projects to run. If empty, run all.",
    )

    from config import default_result_dir

    parser.add_argument(
        "--dir",
        type=str,
        default=default_result_dir,
        help="Directory name to save experiment results.",
    )
    # add the sens list to be run
    from config import all_sens

    parser.add_argument(
        "--sens",
        type=str,
        nargs="+",
        default=all_sens,
        choices=all_sens,
        help="List of sensitivity levels to run.",
    )
    # add the algo list to be run
    from config import all_algos

    parser.add_argument(
        "--algos",
        type=str,
        nargs="+",
        default=all_algos,
        choices=all_algos,
        help="List of callgraph construction algorithms to run.",
    )

    # add an argument to specify whether to append to existing result files or overwrite them
    # called --append, if specified, will append to existing files; otherwise, it will overwrite them
    parser.add_argument(
        "--append",
        action="store_true",
        help="Append to existing result files instead of overwriting them.",
    )

    args = parser.parse_args()
    result_dir = args.dir


    # print args for check
    print("Check Arguments: (Press Enter to continue) or wait for 10 seconds...")
    print(args)
    # wait for 10 seconds or until user presses Enter
    import sys
    import select
    
    ready, _, _ = select.select([sys.stdin], [], [], 10)
    if ready:
        sys.stdin.readline()  # consume the input
    else:
        print("No input received. Continuing with the run...")
    

    run(args)
