/*
 *  Copyright 2018 Alexey Andreev.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
"use strict";

let $rt_startThread = (runner, callback) => {
    let result;
    try {
        result = runner();
    } catch (e) {
        result = e;
    }
    if (typeof callback !== 'undefined') {
        callback(result);
    } else if (result instanceof teavm_globals.Error) {
        throw result;
    }
}
let $rt_suspending = () => false;
let $rt_resuming = () => false;
let $rt_nativeThread = () => null;
let $rt_invalidPointer = () => {};
let $rt_currentThread = null;
let $rt_setThreadObject = threadObject => {
    $rt_currentThread = threadObject;
};
let $rt_getThreadObject = () => {
    return $rt_currentThread;
};