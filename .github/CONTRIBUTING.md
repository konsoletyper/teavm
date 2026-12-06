# Contributing to TeaVM

Hello and thank you for your interest in contributing to the project!

First of all, don't forget that in order to review a PR, the maintainer has to spend their spare time.
Therefore, it's highly appreciated if you are donating to the project. Even a small amount of money, at least $5
per month would be great. Of course, it's fully optional.

You are welcome to suggest a PR, but please consider opening an issue first. Reviewing the PR
does not necessarily save time of the maintainer. PRs are welcome if:

- they are really trivial one-liners;
- they are fixes of typos in the code;
- you've written your PR manually or at least you fully understand the AI-generated PR;
- you want to become a regular contributor.

In the latter case: make sure to reach the maintainer first, either in Discord channel or in GitHub discussions page.

Don't post many PRs at a time. If you want to improve the project in some direction, make sure to contact
the maintainer first and discuss your ideas.

Make sure to clarify in the comment whether you want your PR be reviewed and you want to make further fixes in it,
or it's ok that the maintainer amends the commit and pushes the modified version to the main branch.


## Coding agent policies

AI-generated PRs are not welcome, unless you fully read, understood and verified the code.
By "understanding" we mean:

- If you are contributing to the compiler core, you have written at least one compiler yourself or
  used to work in a team that maintains a compiler. You also have read some compiler book, like
  the Dragon Book, Muchnick, etc.
- If you are contributing to the WebAssembly backend, you understand how WebAssembly works under the hood.
- If you are contributing to the GC, you have written a GC yourself.
- If you are contributing to the Gradle plugin, you understand how Gradle works and have written Gradle plugins.
- And so on.

Otherwise, you are strongly advised to reconsider. Ask the agent to create an issue with clear description
and a self-contained reproducer (JUnit test would be great). Remember, by creating a vibe-coded PR you don't help 
the project, since the maintainer:

- Can also generate the bugfix using AI agent, so writing code or lack of AI agent is not an issue.
- Still has to verify the code, which requires time and effort.


### Class library policy

It's **absolutely** prohibited to ask an AI-agent to contribute to the class library emulation.
Agents may unintentionally reproduce code under incompatible licenses (notably OpenJDK, which is GPL), 
which could cause legal issues. Only possible exceptions are:

- You ask the AI agent to port any Apache 2.0-compatible Java class library implementation 
  (usually, Harmony codebase).
- You ask the AI agent to take some existing Apache 2.0-compatible library with the similar functionality
  and ask to reshape its API to match Java class library.
- You ask the AI agent to take some existing Apache 2.0-compatible library, not written in Java,
  and port it to Java.